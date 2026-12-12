package com.crewmate.social.service;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.dto.SocialAccountResponse;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.dto.YouTubeOAuthConnectionResponse;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.ResourceNotFoundException;
import com.crewmate.social.repository.SocialAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocialAccountServiceTest {

    private static final String TEST_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));

    @Mock
    private SocialAccountRepository socialAccountRepository;

    private TokenEncryptionService tokenEncryptionService;
    private SocialAccountService service;

    @BeforeEach
    void setUp() {
        tokenEncryptionService = new TokenEncryptionService(TEST_AES_KEY);
        service = new SocialAccountService(socialAccountRepository, tokenEncryptionService);
    }

    @Test
    void persistsFirstTimeConnectionWithNullRefreshTokenWhenGoogleOmitsRefreshToken() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        YouTubeChannelInfo channel = new YouTubeChannelInfo(
                "UC_FIRST_TIME",
                "First Channel",
                "https://www.youtube.com/channel/UC_FIRST_TIME"
        );
        GoogleTokenResult tokenResult = new GoogleTokenResult(
                "ya29.first-access",
                null,
                Instant.parse("2026-12-12T19:00:00Z"),
                "https://www.googleapis.com/auth/youtube.readonly",
                "Bearer"
        );

        when(socialAccountRepository.findByUserIdAndPlatformAndExternalAccountId(
                userId, SocialPlatform.YOUTUBE, "UC_FIRST_TIME"
        )).thenReturn(Optional.empty());
        when(socialAccountRepository.saveAndFlush(any(SocialAccount.class))).thenAnswer(inv -> {
            SocialAccount saved = inv.getArgument(0);
            saved.setId(accountId);
            return saved;
        });

        YouTubeOAuthConnectionResponse response = service.connectYouTubeAccount(userId, channel, tokenResult);

        ArgumentCaptor<SocialAccount> captor = ArgumentCaptor.forClass(SocialAccount.class);
        verify(socialAccountRepository).saveAndFlush(captor.capture());
        SocialAccount persisted = captor.getValue();

        assertThat(persisted.getEncryptedAccessToken()).isNotEqualTo("ya29.first-access");
        assertThat(tokenEncryptionService.decrypt(persisted.getEncryptedAccessToken())).isEqualTo("ya29.first-access");
        assertThat(persisted.getEncryptedRefreshToken()).isNull();
        assertThat(persisted.getStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);

        assertThat(response.success()).isTrue();
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.channelId()).isEqualTo("UC_FIRST_TIME");
        assertThat(response.channelName()).isEqualTo("First Channel");
        assertThat(response.connectionStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);
    }

    @Test
    void preservesPreviousEncryptedRefreshTokenWhenReconnectingWithoutNewRefreshToken() {
        UUID userId = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();
        String originalEncryptedRefresh = tokenEncryptionService.encrypt("1//original-refresh-token");

        SocialAccount existing = new SocialAccount();
        existing.setId(existingId);
        existing.setUserId(userId);
        existing.setPlatform(SocialPlatform.YOUTUBE);
        existing.setExternalAccountId("UC_EXISTING");
        existing.setExternalAccountName("Old Channel Name");
        existing.setEncryptedAccessToken(tokenEncryptionService.encrypt("ya29.old-access"));
        existing.setEncryptedRefreshToken(originalEncryptedRefresh);
        existing.setStatus(SocialConnectionStatus.NEEDS_REAUTH);

        YouTubeChannelInfo updatedChannel = new YouTubeChannelInfo(
                "UC_EXISTING",
                "Updated Channel Name",
                "https://www.youtube.com/channel/UC_EXISTING"
        );
        GoogleTokenResult tokenResult = new GoogleTokenResult(
                "ya29.new-access",
                null,
                Instant.parse("2026-12-12T20:00:00Z"),
                "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly",
                "Bearer"
        );

        when(socialAccountRepository.findByUserIdAndPlatformAndExternalAccountId(
                userId, SocialPlatform.YOUTUBE, "UC_EXISTING"
        )).thenReturn(Optional.of(existing));
        when(socialAccountRepository.saveAndFlush(any(SocialAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        YouTubeOAuthConnectionResponse response = service.connectYouTubeAccount(userId, updatedChannel, tokenResult);

        assertThat(response.accountId()).isEqualTo(existingId);
        assertThat(response.channelName()).isEqualTo("Updated Channel Name");
        assertThat(response.connectionStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);
        assertThat(existing.getEncryptedRefreshToken()).isEqualTo(originalEncryptedRefresh);
        assertThat(tokenEncryptionService.decrypt(existing.getEncryptedAccessToken())).isEqualTo("ya29.new-access");
        assertThat(tokenEncryptionService.decrypt(existing.getEncryptedRefreshToken()))
                .isEqualTo("1//original-refresh-token");
    }

    @Test
    void listsGetsAndEnforcesOwnershipOnAccountQueries() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId("UC_DASH_1");
        account.setExternalAccountName("Just Being Gaurav");
        account.setExternalAccountUrl("https://www.youtube.com/channel/UC_DASH_1");
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt("ya29.access"));
        account.setGrantedScopes("https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly");
        account.setTokenExpiresAt(Instant.parse("2026-12-13T01:00:00Z"));
        account.setStatus(SocialConnectionStatus.ACTIVE);

        when(socialAccountRepository.findAllByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(account));
        when(socialAccountRepository.findAllByUserIdAndPlatformOrderByCreatedAtDesc(userId, SocialPlatform.YOUTUBE))
                .thenReturn(List.of(account));
        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(account));
        when(socialAccountRepository.findByIdAndUserId(accountId, otherUserId)).thenReturn(Optional.empty());

        List<SocialAccountResponse> all = service.listAccounts(userId, null);
        assertThat(all).hasSize(1);
        assertThat(all.get(0).accountId()).isEqualTo(accountId);
        assertThat(all.get(0).externalAccountName()).isEqualTo("Just Being Gaurav");
        assertThat(all.get(0).grantedScopes()).containsExactly(
                "https://www.googleapis.com/auth/youtube.readonly",
                "https://www.googleapis.com/auth/yt-analytics.readonly"
        );

        assertThat(service.listAccounts(userId, SocialPlatform.YOUTUBE)).hasSize(1);
        assertThat(service.getAccount(userId, accountId).externalAccountId()).isEqualTo("UC_DASH_1");
        assertThatThrownBy(() -> service.getAccount(otherUserId, accountId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateRefreshedTokensPreservesRefreshTokenAndMarkNeedsReauthUpdatesStatus() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String existingEncryptedRefresh = tokenEncryptionService.encrypt("1//existing-refresh");

        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId("UC_1");
        account.setExternalAccountName("Old Title");
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt("ya29.old"));
        account.setEncryptedRefreshToken(existingEncryptedRefresh);
        account.setGrantedScopes("https://www.googleapis.com/auth/youtube.readonly");
        account.setStatus(SocialConnectionStatus.ACTIVE);

        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(account));
        when(socialAccountRepository.saveAndFlush(any(SocialAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        service.updateRefreshedTokens(userId, accountId, new GoogleTokenResult(
                "ya29.renewed",
                null,
                Instant.parse("2026-12-13T02:00:00Z"),
                "",
                "Bearer"
        ));

        assertThat(tokenEncryptionService.decrypt(account.getEncryptedAccessToken())).isEqualTo("ya29.renewed");
        assertThat(account.getEncryptedRefreshToken()).isEqualTo(existingEncryptedRefresh);
        assertThat(account.getGrantedScopes()).isEqualTo("https://www.googleapis.com/auth/youtube.readonly");

        service.markNeedsReauth(userId, accountId);
        assertThat(account.getStatus()).isEqualTo(SocialConnectionStatus.NEEDS_REAUTH);
    }
}
