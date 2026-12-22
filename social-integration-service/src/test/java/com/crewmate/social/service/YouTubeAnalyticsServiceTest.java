package com.crewmate.social.service;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.ChannelAnalyticsResponse;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.ResourceNotFoundException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.repository.SocialAccountRepository;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsReportTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class YouTubeAnalyticsServiceTest {

    private static final String TEST_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    // 2026-12-14T06:00:00Z is 2026-12-13 22:00 PST (America/Los_Angeles)
    private static final Instant FIXED_UTC_BOUNDARY = Instant.parse("2026-12-14T06:00:00Z");

    @Mock
    private SocialAccountRepository socialAccountRepository;

    @Mock
    private GoogleTokenClient googleTokenClient;

    @Mock
    private YouTubeAnalyticsClient analyticsClient;

    private TokenEncryptionService tokenEncryptionService;
    private SocialAccountService socialAccountService;
    private YouTubeAnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        tokenEncryptionService = new TokenEncryptionService(TEST_AES_KEY);
        socialAccountService = new SocialAccountService(socialAccountRepository, tokenEncryptionService);
        Clock fixedClock = Clock.fixed(FIXED_UTC_BOUNDARY, ZoneOffset.UTC);
        YouTubeAccessTokenResolver tokenResolver = new YouTubeAccessTokenResolver(
                socialAccountService, tokenEncryptionService, googleTokenClient, fixedClock
        );
        analyticsService = new YouTubeAnalyticsService(
                socialAccountService, tokenResolver, analyticsClient, YouTubeAnalyticsCacheTest.disabledCache(), fixedClock
        );
    }

    @Test
    void enforcesInclusiveDateBoundariesAndValidatesBeforeTouchingDbOrGoogle() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        // startDate > endDate -> 400
        assertThatThrownBy(() -> analyticsService.getChannelAnalytics(
                userId, accountId, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 5)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("startDate");

        // 366 inclusive days (2025-12-11 .. 2026-12-11) -> rejected
        assertThatThrownBy(() -> analyticsService.getChannelAnalytics(
                userId, accountId, LocalDate.of(2025, 12, 11), LocalDate.of(2026, 12, 11)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("365");

        verifyNoInteractions(socialAccountRepository, analyticsClient, googleTokenClient);

        // Exactly 365 inclusive days (2025-12-12 .. 2026-12-11) -> allowed
        SocialAccount account = buildAccount(
                userId, accountId, "UC_BOUNDARY", SocialConnectionStatus.ACTIVE, YouTubeOAuthService.YOUTUBE_SCOPES
        );
        LocalDate start365 = LocalDate.of(2025, 12, 12);
        LocalDate end365 = LocalDate.of(2026, 12, 11);
        assertThat(ChronoUnit.DAYS.between(start365, end365) + 1).isEqualTo(365);

        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(account));
        when(analyticsClient.queryChannelReport(
                "ya29.valid", "UC_BOUNDARY", start365, end365,
                YouTubeAnalyticsService.CHANNEL_METRICS, null, null
        )).thenReturn(new AnalyticsReportTable(List.of()));
        when(analyticsClient.queryChannelReport(
                "ya29.valid", "UC_BOUNDARY", start365, end365,
                YouTubeAnalyticsService.CHANNEL_METRICS, "day", "day"
        )).thenReturn(new AnalyticsReportTable(List.of()));

        ChannelAnalyticsResponse res = analyticsService.getChannelAnalytics(userId, accountId, start365, end365);
        assertThat(res.startDate()).isEqualTo(start365);
        assertThat(res.endDate()).isEqualTo(end365);
    }

    @Test
    void defaultsUsePacificTimeMinusReportingLagAndExactly28InclusiveDaysWhilePreservingExplicitDates() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(
                userId, accountId, "UC_STORED_ID", SocialConnectionStatus.ACTIVE, YouTubeOAuthService.YOUTUBE_SCOPES
        );

        // At 2026-12-14T06:00:00Z, UTC is Dec 14 but America/Los_Angeles is Dec 13.
        // Conservative 2-day lag -> default endDate = 2026-12-11; 28 inclusive days -> startDate = 2026-11-14.
        LocalDate expectedDefaultEnd = LocalDate.of(2026, 12, 11);
        LocalDate expectedDefaultStart = LocalDate.of(2026, 11, 14);
        assertThat(ChronoUnit.DAYS.between(expectedDefaultStart, expectedDefaultEnd) + 1).isEqualTo(28);

        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(account));
        when(analyticsClient.queryChannelReport(
                "ya29.valid", "UC_STORED_ID", expectedDefaultStart, expectedDefaultEnd,
                YouTubeAnalyticsService.CHANNEL_METRICS, null, null
        )).thenReturn(new AnalyticsReportTable(List.of()));
        when(analyticsClient.queryChannelReport(
                "ya29.valid", "UC_STORED_ID", expectedDefaultStart, expectedDefaultEnd,
                YouTubeAnalyticsService.CHANNEL_METRICS, "day", "day"
        )).thenReturn(new AnalyticsReportTable(List.of()));

        ChannelAnalyticsResponse defaultResponse = analyticsService.getChannelAnalytics(userId, accountId, null, null);
        assertThat(defaultResponse.startDate()).isEqualTo(expectedDefaultStart);
        assertThat(defaultResponse.endDate()).isEqualTo(expectedDefaultEnd);
        assertThat(defaultResponse.summary().views()).isZero();
        assertThat(defaultResponse.dailyMetrics()).isEmpty();

        // Explicit dates must pass through unchanged (no lag subtraction or TZ shift)
        LocalDate explicitStart = LocalDate.of(2026, 12, 1);
        LocalDate explicitEnd = LocalDate.of(2026, 12, 14);
        when(analyticsClient.queryChannelReport(
                "ya29.valid", "UC_STORED_ID", explicitStart, explicitEnd,
                YouTubeAnalyticsService.CHANNEL_METRICS, null, null
        )).thenReturn(new AnalyticsReportTable(List.of()));
        when(analyticsClient.queryChannelReport(
                "ya29.valid", "UC_STORED_ID", explicitStart, explicitEnd,
                YouTubeAnalyticsService.CHANNEL_METRICS, "day", "day"
        )).thenReturn(new AnalyticsReportTable(List.of()));

        ChannelAnalyticsResponse explicitResponse = analyticsService.getChannelAnalytics(
                userId, accountId, explicitStart, explicitEnd
        );
        assertThat(explicitResponse.startDate()).isEqualTo(explicitStart);
        assertThat(explicitResponse.endDate()).isEqualTo(explicitEnd);

        verify(analyticsClient).queryChannelReport(
                "ya29.valid", "UC_STORED_ID", expectedDefaultStart, expectedDefaultEnd,
                YouTubeAnalyticsService.CHANNEL_METRICS, null, null
        );
        verify(analyticsClient).queryChannelReport(
                "ya29.valid", "UC_STORED_ID", expectedDefaultStart, expectedDefaultEnd,
                YouTubeAnalyticsService.CHANNEL_METRICS, "day", "day"
        );
    }

    @Test
    void enforcesOwnershipStatusAndRequiredAnalyticsScope() {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        when(socialAccountRepository.findByIdAndUserId(accountId, stranger)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> analyticsService.getChannelAnalytics(stranger, accountId, null, null))
                .isInstanceOf(ResourceNotFoundException.class);

        SocialAccount disconnected = buildAccount(
                owner, accountId, "UC_1", SocialConnectionStatus.DISCONNECTED,
                YouTubeOAuthService.YOUTUBE_SCOPES
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(disconnected));
        assertThatThrownBy(() -> analyticsService.getChannelAnalytics(owner, accountId, null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        SocialAccount needsReauth = buildAccount(
                owner, accountId, "UC_1", SocialConnectionStatus.NEEDS_REAUTH,
                YouTubeOAuthService.YOUTUBE_SCOPES
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(needsReauth));
        assertThatThrownBy(() -> analyticsService.getChannelAnalytics(owner, accountId, null, null))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);

        SocialAccount missingScope = buildAccount(
                owner, accountId, "UC_1", SocialConnectionStatus.ACTIVE,
                "https://www.googleapis.com/auth/youtube.readonly"
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(missingScope));
        assertThatThrownBy(() -> analyticsService.getChannelAnalytics(owner, accountId, null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(analyticsClient);
    }

    private SocialAccount buildAccount(
            UUID userId,
            UUID accountId,
            String channelId,
            SocialConnectionStatus status,
            String scopes
    ) {
        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId(channelId);
        account.setExternalAccountName("Just Being Gaurav");
        account.setExternalAccountUrl("https://www.youtube.com/channel/" + channelId);
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt("ya29.valid"));
        account.setEncryptedRefreshToken(tokenEncryptionService.encrypt("1//refresh"));
        account.setTokenExpiresAt(FIXED_UTC_BOUNDARY.plusSeconds(1800));
        account.setGrantedScopes(scopes);
        account.setStatus(status);
        return account;
    }
}
