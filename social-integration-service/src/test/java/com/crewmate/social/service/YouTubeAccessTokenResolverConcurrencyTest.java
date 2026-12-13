package com.crewmate.social.service;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.repository.SocialAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class YouTubeAccessTokenResolverConcurrencyTest {

    @Autowired
    private YouTubeAccessTokenResolver tokenResolver;

    @Autowired
    private SocialAccountRepository socialAccountRepository;

    @Autowired
    private TokenEncryptionService tokenEncryptionService;

    @MockitoBean
    private GoogleTokenClient googleTokenClient;

    @BeforeEach
    void setUp() {
        socialAccountRepository.deleteAll();
        reset(googleTokenClient);
    }

    @Test
    void simultaneousRefreshesOnExpiredAccountCallGoogleOnceAndPreserveRotatedRefreshToken() throws Exception {
        UUID userId = UUID.randomUUID();
        SocialAccount expiredAccount = new SocialAccount();
        expiredAccount.setUserId(userId);
        expiredAccount.setPlatform(SocialPlatform.YOUTUBE);
        expiredAccount.setExternalAccountId("UC_CONCURRENT_REFRESH");
        expiredAccount.setExternalAccountName("Concurrent Channel");
        expiredAccount.setEncryptedAccessToken(tokenEncryptionService.encrypt("ya29.expired-token"));
        expiredAccount.setEncryptedRefreshToken(tokenEncryptionService.encrypt("1//initial-refresh"));
        expiredAccount.setTokenExpiresAt(Instant.now().minusSeconds(60));
        expiredAccount.setGrantedScopes(YouTubeOAuthService.YOUTUBE_SCOPES);
        expiredAccount.setStatus(SocialConnectionStatus.ACTIVE);
        SocialAccount saved = socialAccountRepository.saveAndFlush(expiredAccount);

        when(googleTokenClient.refreshAccessToken("1//initial-refresh")).thenAnswer(inv -> {
            Thread.sleep(150);
            return new GoogleTokenResult(
                    "ya29.single-winner-access",
                    "1//rotated-winner-refresh",
                    Instant.now().plusSeconds(3600),
                    YouTubeOAuthService.YOUTUBE_SCOPES,
                    "Bearer"
            );
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Callable<String> task = () -> {
                ready.countDown();
                assertThat(go.await(5, TimeUnit.SECONDS)).isTrue();
                return tokenResolver.executeWithValidAccessToken(saved, token -> token);
            };
            Future<String> f1 = pool.submit(task);
            Future<String> f2 = pool.submit(task);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<String> results = List.of(
                    f1.get(10, TimeUnit.SECONDS),
                    f2.get(10, TimeUnit.SECONDS)
            );
            assertThat(results).containsExactly("ya29.single-winner-access", "ya29.single-winner-access");
        } finally {
            pool.shutdownNow();
        }

        verify(googleTokenClient, times(1)).refreshAccessToken("1//initial-refresh");

        SocialAccount updated = socialAccountRepository.findById(saved.getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);
        assertThat(updated.getTokenRefreshLockId()).isNull();
        assertThat(updated.getTokenRefreshStartedAt()).isNull();
        assertThat(tokenEncryptionService.decrypt(updated.getEncryptedAccessToken()))
                .isEqualTo("ya29.single-winner-access");
        assertThat(tokenEncryptionService.decrypt(updated.getEncryptedRefreshToken()))
                .isEqualTo("1//rotated-winner-refresh");
    }

    @Test
    void expiredCrashAbandonedLeaseIsRecoveredAutomaticallyBySubsequentRequest() {
        UUID userId = UUID.randomUUID();
        SocialAccount crashedAccount = new SocialAccount();
        crashedAccount.setUserId(userId);
        crashedAccount.setPlatform(SocialPlatform.YOUTUBE);
        crashedAccount.setExternalAccountId("UC_CRASHED");
        crashedAccount.setExternalAccountName("Crashed Channel");
        crashedAccount.setEncryptedAccessToken(tokenEncryptionService.encrypt("ya29.expired"));
        crashedAccount.setEncryptedRefreshToken(tokenEncryptionService.encrypt("1//valid-refresh"));
        crashedAccount.setTokenExpiresAt(Instant.now().minusSeconds(120));
        crashedAccount.setGrantedScopes(YouTubeOAuthService.YOUTUBE_SCOPES);
        crashedAccount.setStatus(SocialConnectionStatus.ACTIVE);
        crashedAccount.setTokenRefreshLockId("dead-instance-lease");
        crashedAccount.setTokenRefreshStartedAt(Instant.now().minusSeconds(90));
        SocialAccount saved = socialAccountRepository.saveAndFlush(crashedAccount);

        when(googleTokenClient.refreshAccessToken("1//valid-refresh")).thenReturn(new GoogleTokenResult(
                "ya29.recovered-access",
                null,
                Instant.now().plusSeconds(3600),
                YouTubeOAuthService.YOUTUBE_SCOPES,
                "Bearer"
        ));

        String accessToken = tokenResolver.executeWithValidAccessToken(saved, token -> token);

        assertThat(accessToken).isEqualTo("ya29.recovered-access");
        SocialAccount recovered = socialAccountRepository.findById(saved.getId()).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);
        assertThat(recovered.getTokenRefreshLockId()).isNull();
        assertThat(recovered.getTokenRefreshStartedAt()).isNull();
        assertThat(tokenEncryptionService.decrypt(recovered.getEncryptedAccessToken()))
                .isEqualTo("ya29.recovered-access");
        assertThat(tokenEncryptionService.decrypt(recovered.getEncryptedRefreshToken()))
                .isEqualTo("1//valid-refresh");
    }
}
