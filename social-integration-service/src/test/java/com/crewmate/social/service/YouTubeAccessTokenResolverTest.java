package com.crewmate.social.service;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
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
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class YouTubeAccessTokenResolverTest {

    private static final String TEST_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final Instant FIXED_NOW = Instant.parse("2026-12-13T18:00:00Z");

    @Mock
    private SocialAccountService socialAccountService;

    @Mock
    private GoogleTokenClient googleTokenClient;

    private TokenEncryptionService tokenEncryptionService;
    private YouTubeAccessTokenResolver resolver;

    @BeforeEach
    void setUp() {
        tokenEncryptionService = new TokenEncryptionService(TEST_AES_KEY);
        resolver = new YouTubeAccessTokenResolver(
                socialAccountService,
                tokenEncryptionService,
                googleTokenClient,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                3,
                0L
        );
    }

    @Test
    void reusesExistingValidAccessTokenWithoutRefreshing(CapturedOutput logs) {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String rawAccess = "ya29.valid-secret-token";
        SocialAccount account = buildAccount(
                userId, accountId, rawAccess, "1//refresh-secret", FIXED_NOW.plusSeconds(600),
                SocialConnectionStatus.ACTIVE
        );

        String result = resolver.executeWithValidAccessToken(account, token -> {
            assertThat(token).isEqualTo(rawAccess);
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        verifyNoInteractions(googleTokenClient);
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(rawAccess, "1//refresh-secret");
    }

    @Test
    void refreshesNearExpiringTokenUnderLeaseAndPreservesStatusOnTransientErrors(CapturedOutput logs) {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String storedRefresh = "1//original-refresh-secret";
        String newAccess = "ya29.renewed-secret";

        SocialAccount nearExpiry = buildAccount(
                userId, accountId, "ya29.old-access", storedRefresh, FIXED_NOW.plusSeconds(30),
                SocialConnectionStatus.ACTIVE
        );
        SocialAccount renewedEntity = buildAccount(
                userId, accountId, newAccess, storedRefresh, FIXED_NOW.plusSeconds(3600),
                SocialConnectionStatus.ACTIVE
        );

        when(socialAccountService.getOwnedAccount(userId, accountId))
                .thenReturn(nearExpiry, nearExpiry, renewedEntity);
        when(socialAccountService.tryAcquireRefreshLease(eq(userId), eq(accountId), anyString(), eq(FIXED_NOW), any()))
                .thenReturn(true);
        GoogleTokenResult tokenResult = new GoogleTokenResult(
                newAccess, null, FIXED_NOW.plusSeconds(3600), "", "Bearer"
        );
        when(googleTokenClient.refreshAccessToken(storedRefresh)).thenReturn(tokenResult);
        when(socialAccountService.completeRefreshWithLease(
                eq(userId), eq(accountId), anyString(), eq(tokenResult), eq(FIXED_NOW)
        )).thenReturn(true);

        String resolved = resolver.executeWithValidAccessToken(nearExpiry, token -> token);

        assertThat(resolved).isEqualTo(newAccess);
        verify(socialAccountService).completeRefreshWithLease(
                eq(userId), eq(accountId), anyString(), eq(tokenResult), eq(FIXED_NOW)
        );
        verify(socialAccountService, never()).markNeedsReauthWithLease(any(), any(), anyString(), any());

        // Transient 502 must release lease without marking NEEDS_REAUTH
        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(nearExpiry, nearExpiry);
        doThrow(new SocialIntegrationException(HttpStatus.BAD_GATEWAY, "Transient failure"))
                .when(googleTokenClient).refreshAccessToken(storedRefresh);

        assertThatThrownBy(() -> resolver.executeWithValidAccessToken(nearExpiry, token -> token))
                .isInstanceOf(SocialIntegrationException.class);
        verify(socialAccountService).releaseRefreshLease(eq(userId), eq(accountId), anyString(), eq(FIXED_NOW));
        verify(socialAccountService, never()).markNeedsReauthWithLease(any(), any(), anyString(), any());
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(storedRefresh, newAccess);
    }

    @Test
    void waitsWhenAnotherWorkerHoldsLeaseAndUsesPeerRenewedTokenWithoutDuplicateGoogleCall() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount expired = buildAccount(
                userId, accountId, "ya29.old", "1//refresh", FIXED_NOW.minusSeconds(10),
                SocialConnectionStatus.ACTIVE
        );
        SocialAccount peerRenewed = buildAccount(
                userId, accountId, "ya29.peer-renewed", "1//refresh-rotated", FIXED_NOW.plusSeconds(3600),
                SocialConnectionStatus.ACTIVE
        );

        when(socialAccountService.getOwnedAccount(userId, accountId))
                .thenReturn(expired, peerRenewed);
        when(socialAccountService.tryAcquireRefreshLease(eq(userId), eq(accountId), anyString(), eq(FIXED_NOW), any()))
                .thenReturn(false);

        String resolved = resolver.executeWithValidAccessToken(expired, token -> token);

        assertThat(resolved).isEqualTo("ya29.peer-renewed");
        verifyNoInteractions(googleTokenClient);
    }

    @Test
    void usesWinnerTokenWhenLeaseExpiresBeforeCompletionAndThrows503WhenContentionExhausted() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount expired = buildAccount(
                userId, accountId, "ya29.old", "1//refresh", FIXED_NOW.minusSeconds(10),
                SocialConnectionStatus.ACTIVE
        );
        SocialAccount supersededWinner = buildAccount(
                userId, accountId, "ya29.winner-token", "1//winner-refresh", FIXED_NOW.plusSeconds(3600),
                SocialConnectionStatus.ACTIVE
        );

        when(socialAccountService.getOwnedAccount(userId, accountId))
                .thenReturn(expired, expired, supersededWinner);
        when(socialAccountService.tryAcquireRefreshLease(eq(userId), eq(accountId), anyString(), eq(FIXED_NOW), any()))
                .thenReturn(true);
        GoogleTokenResult lateResult = new GoogleTokenResult(
                "ya29.stale-late", "1//stale-rotated", FIXED_NOW.plusSeconds(3600), "", "Bearer"
        );
        when(googleTokenClient.refreshAccessToken("1//refresh")).thenReturn(lateResult);
        when(socialAccountService.completeRefreshWithLease(
                eq(userId), eq(accountId), anyString(), eq(lateResult), eq(FIXED_NOW)
        )).thenReturn(false);

        String resolved = resolver.executeWithValidAccessToken(expired, token -> token);
        assertThat(resolved).isEqualTo("ya29.winner-token");

        // Contention exhausted -> 503 Service Unavailable
        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(expired);
        when(socialAccountService.tryAcquireRefreshLease(eq(userId), eq(accountId), anyString(), eq(FIXED_NOW), any()))
                .thenReturn(false);
        assertThatThrownBy(() -> resolver.executeWithValidAccessToken(expired, token -> token))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    void reactive401RetriesOnceAndMarksNeedsReauthIfTokenUnchangedOnPersistent401() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount cached = buildAccount(
                userId, accountId, "ya29.stale", "1//refresh", FIXED_NOW.plusSeconds(1200),
                SocialConnectionStatus.ACTIVE
        );
        SocialAccount renewed = buildAccount(
                userId, accountId, "ya29.fresh", "1//refresh", FIXED_NOW.plusSeconds(3600),
                SocialConnectionStatus.ACTIVE
        );

        when(socialAccountService.getOwnedAccount(userId, accountId))
                .thenReturn(cached, cached, renewed);
        when(socialAccountService.tryAcquireRefreshLease(eq(userId), eq(accountId), anyString(), eq(FIXED_NOW), any()))
                .thenReturn(true);
        GoogleTokenResult tokenResult = new GoogleTokenResult(
                "ya29.fresh", null, FIXED_NOW.plusSeconds(3600), "", "Bearer"
        );
        when(googleTokenClient.refreshAccessToken("1//refresh")).thenReturn(tokenResult);
        when(socialAccountService.completeRefreshWithLease(
                eq(userId), eq(accountId), anyString(), eq(tokenResult), eq(FIXED_NOW)
        )).thenReturn(true);

        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> resolver.executeWithValidAccessToken(cached, token -> {
            attempts.incrementAndGet();
            throw new GoogleAuthorizationRevokedException();
        })).isInstanceOf(GoogleAuthorizationRevokedException.class);

        assertThat(attempts.get()).isEqualTo(2);
        verify(socialAccountService).markNeedsReauthIfTokenUnchanged(
                userId, accountId, renewed.getEncryptedAccessToken(), FIXED_NOW
        );
    }

    private SocialAccount buildAccount(
            UUID userId,
            UUID accountId,
            String rawAccess,
            String rawRefresh,
            Instant expiresAt,
            SocialConnectionStatus status
    ) {
        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId("UC_TEST");
        account.setExternalAccountName("Creator");
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt(rawAccess));
        account.setEncryptedRefreshToken(tokenEncryptionService.encryptNullable(rawRefresh));
        account.setTokenExpiresAt(expiresAt);
        account.setGrantedScopes(
                "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly"
        );
        account.setStatus(status);
        return account;
    }
}
