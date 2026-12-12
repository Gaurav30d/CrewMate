package com.crewmate.social.service;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.dto.SocialAccountResponse;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocialAccountRefreshServiceTest {

    private static final String TEST_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final Instant FIXED_NOW = Instant.parse("2026-12-13T00:00:00Z");

    @Mock
    private SocialAccountService socialAccountService;

    @Mock
    private GoogleTokenClient googleTokenClient;

    @Mock
    private YouTubeChannelClient youTubeChannelClient;

    private TokenEncryptionService tokenEncryptionService;
    private SocialAccountRefreshService refreshService;

    @BeforeEach
    void setUp() {
        tokenEncryptionService = new TokenEncryptionService(TEST_AES_KEY);
        refreshService = new SocialAccountRefreshService(
                socialAccountService,
                tokenEncryptionService,
                googleTokenClient,
                youTubeChannelClient,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void refreshesChannelDetailsDirectlyWhenAccessTokenIsValid() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(userId, accountId, "ya29.valid", "1//refresh", FIXED_NOW.plusSeconds(1800));
        YouTubeChannelInfo updatedChannel = new YouTubeChannelInfo(
                "UC_1", "Just Being Gaurav Live", "https://www.youtube.com/channel/UC_1"
        );
        SocialAccountResponse expected = buildResponse(accountId, "Just Being Gaurav Live", SocialConnectionStatus.ACTIVE);

        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(account);
        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh("ya29.valid")).thenReturn(updatedChannel);
        when(socialAccountService.updateRefreshedChannelDetails(userId, accountId, updatedChannel)).thenReturn(expected);

        SocialAccountResponse response = refreshService.refreshAccount(userId, accountId);

        assertThat(response.externalAccountName()).isEqualTo("Just Being Gaurav Live");
        verifyNoInteractions(googleTokenClient);
    }

    @Test
    void renewsExpiredAccessTokenAndUpdatesChannelDetails() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(userId, accountId, "ya29.expired", "1//refresh", FIXED_NOW.minusSeconds(60));
        GoogleTokenResult renewed = new GoogleTokenResult(
                "ya29.new-access", null, FIXED_NOW.plusSeconds(3600), "https://www.googleapis.com/auth/youtube.readonly", "Bearer"
        );
        YouTubeChannelInfo updatedChannel = new YouTubeChannelInfo(
                "UC_1", "Updated Channel", "https://www.youtube.com/channel/UC_1"
        );
        SocialAccountResponse expected = buildResponse(accountId, "Updated Channel", SocialConnectionStatus.ACTIVE);

        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(account);
        when(googleTokenClient.refreshAccessToken("1//refresh")).thenReturn(renewed);
        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh("ya29.new-access")).thenReturn(updatedChannel);
        when(socialAccountService.updateRefreshedChannelDetails(userId, accountId, updatedChannel)).thenReturn(expected);

        SocialAccountResponse response = refreshService.refreshAccount(userId, accountId);

        assertThat(response.connectionStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);
        verify(socialAccountService).updateRefreshedTokens(userId, accountId, renewed);
        verify(socialAccountService).updateRefreshedChannelDetails(userId, accountId, updatedChannel);
    }

    @Test
    void retriesWithRefreshTokenWhenCachedAccessTokenGetsUnauthorized401() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(userId, accountId, "ya29.stale", "1//refresh", FIXED_NOW.plusSeconds(1200));
        GoogleTokenResult renewed = new GoogleTokenResult(
                "ya29.renewed", null, FIXED_NOW.plusSeconds(3600), "", "Bearer"
        );
        YouTubeChannelInfo channelInfo = new YouTubeChannelInfo(
                "UC_1", "Recovered Channel", "https://www.youtube.com/channel/UC_1"
        );
        SocialAccountResponse expected = buildResponse(accountId, "Recovered Channel", SocialConnectionStatus.ACTIVE);

        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(account);
        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh("ya29.stale"))
                .thenThrow(new GoogleAuthorizationRevokedException());
        when(googleTokenClient.refreshAccessToken("1//refresh")).thenReturn(renewed);
        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh("ya29.renewed")).thenReturn(channelInfo);
        when(socialAccountService.updateRefreshedChannelDetails(userId, accountId, channelInfo)).thenReturn(expected);

        SocialAccountResponse response = refreshService.refreshAccount(userId, accountId);

        assertThat(response.externalAccountName()).isEqualTo("Recovered Channel");
        verify(socialAccountService, never()).markNeedsReauth(any(), any());
    }

    @Test
    void marksNeedsReauthWhenRefreshTokenMissingOrRejectedByGoogle() {
        UUID userId = UUID.randomUUID();
        UUID accountIdMissingRefresh = UUID.randomUUID();
        SocialAccount withoutRefresh = buildAccount(
                userId, accountIdMissingRefresh, "ya29.expired", null, FIXED_NOW.minusSeconds(10)
        );
        when(socialAccountService.getOwnedAccount(userId, accountIdMissingRefresh)).thenReturn(withoutRefresh);

        assertThatThrownBy(() -> refreshService.refreshAccount(userId, accountIdMissingRefresh))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        verify(socialAccountService).markNeedsReauth(userId, accountIdMissingRefresh);
        verifyNoInteractions(googleTokenClient);

        UUID accountIdRevoked = UUID.randomUUID();
        SocialAccount revoked = buildAccount(
                userId, accountIdRevoked, "ya29.expired", "1//revoked", FIXED_NOW.minusSeconds(10)
        );
        when(socialAccountService.getOwnedAccount(userId, accountIdRevoked)).thenReturn(revoked);
        when(googleTokenClient.refreshAccessToken("1//revoked"))
                .thenThrow(new GoogleAuthorizationRevokedException());

        assertThatThrownBy(() -> refreshService.refreshAccount(userId, accountIdRevoked))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        verify(socialAccountService).markNeedsReauth(userId, accountIdRevoked);
    }

    @Test
    void keepsExistingStatusUntouchedOnTemporaryUpstreamErrors() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(userId, accountId, "ya29.expired", "1//refresh", FIXED_NOW.minusSeconds(10));

        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(account);
        when(googleTokenClient.refreshAccessToken("1//refresh"))
                .thenThrow(new SocialIntegrationException(HttpStatus.BAD_GATEWAY, "Failed to refresh YouTube account details"));

        assertThatThrownBy(() -> refreshService.refreshAccount(userId, accountId))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(socialAccountService, never()).markNeedsReauth(eq(userId), eq(accountId));
    }

    private SocialAccount buildAccount(
            UUID userId,
            UUID accountId,
            String rawAccessToken,
            String rawRefreshToken,
            Instant expiresAt
    ) {
        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId("UC_1");
        account.setExternalAccountName("Just Being Gaurav");
        account.setExternalAccountUrl("https://www.youtube.com/channel/UC_1");
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt(rawAccessToken));
        account.setEncryptedRefreshToken(tokenEncryptionService.encryptNullable(rawRefreshToken));
        account.setTokenExpiresAt(expiresAt);
        account.setGrantedScopes("https://www.googleapis.com/auth/youtube.readonly");
        account.setStatus(SocialConnectionStatus.ACTIVE);
        return account;
    }

    private SocialAccountResponse buildResponse(UUID accountId, String title, SocialConnectionStatus status) {
        return new SocialAccountResponse(
                accountId,
                SocialPlatform.YOUTUBE,
                "UC_1",
                title,
                "https://www.youtube.com/channel/UC_1",
                status,
                List.of("https://www.googleapis.com/auth/youtube.readonly"),
                FIXED_NOW.plusSeconds(3600),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW
        );
    }
}
