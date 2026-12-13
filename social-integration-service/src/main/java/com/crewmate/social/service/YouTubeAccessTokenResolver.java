package com.crewmate.social.service;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;

/**
 * Resolves valid, decrypted YouTube OAuth access tokens for an ownership-validated account,
 * coordinating concurrent refreshes via short-lived database leases with crash recovery.
 *
 * <p>Deliberately non-transactional so database connections are never held open across Google HTTP calls.
 */
@Service
public class YouTubeAccessTokenResolver {

    static final Duration EXPIRY_SAFETY_BUFFER = Duration.ofSeconds(60);
    static final Duration REFRESH_LEASE_TTL = Duration.ofSeconds(30);
    private static final int DEFAULT_MAX_CONTENTION_POLLS = 15;
    private static final long DEFAULT_POLL_SLEEP_MS = 100L;

    private static final Logger log = LoggerFactory.getLogger(YouTubeAccessTokenResolver.class);

    private final SocialAccountService socialAccountService;
    private final TokenEncryptionService tokenEncryptionService;
    private final GoogleTokenClient googleTokenClient;
    private final Clock clock;
    private final int maxContentionPolls;
    private final long pollSleepMs;

    @Autowired
    public YouTubeAccessTokenResolver(
            SocialAccountService socialAccountService,
            TokenEncryptionService tokenEncryptionService,
            GoogleTokenClient googleTokenClient,
            Clock clock
    ) {
        this(
                socialAccountService,
                tokenEncryptionService,
                googleTokenClient,
                clock,
                DEFAULT_MAX_CONTENTION_POLLS,
                DEFAULT_POLL_SLEEP_MS
        );
    }

    /**
     * Test constructor allowing bounded contention polling intervals to be configured deterministically.
     */
    YouTubeAccessTokenResolver(
            SocialAccountService socialAccountService,
            TokenEncryptionService tokenEncryptionService,
            GoogleTokenClient googleTokenClient,
            Clock clock,
            int maxContentionPolls,
            long pollSleepMs
    ) {
        this.socialAccountService = socialAccountService;
        this.tokenEncryptionService = tokenEncryptionService;
        this.googleTokenClient = googleTokenClient;
        this.clock = clock;
        this.maxContentionPolls = Math.max(1, maxContentionPolls);
        this.pollSleepMs = Math.max(0L, pollSleepMs);
    }

    /**
     * Executes {@code action} with a usable YouTube Bearer access token for {@code account}.
     * Refreshes proactively when expired or within 60 seconds of expiry using a DB refresh lease,
     * and performs a single reactive refresh-and-retry if Google rejects a cached token with HTTP 401.
     */
    public <T> T executeWithValidAccessToken(SocialAccount account, Function<String, T> action) {
        if (account == null) {
            throw new IllegalArgumentException("Social account is required");
        }
        if (action == null) {
            throw new IllegalArgumentException("Action is required");
        }

        UUID userId = account.getUserId();
        UUID accountId = account.getId();

        validateUsableAccount(account);

        if (needsTokenRefresh(account)) {
            ResolvedToken resolved = resolveOrRenewWithLease(userId, accountId, null);
            return executeWithRevocationGuard(userId, accountId, resolved, action);
        }

        String cachedEncryptedToken = account.getEncryptedAccessToken();
        String cachedToken = tokenEncryptionService.decrypt(cachedEncryptedToken);
        try {
            return action.apply(cachedToken);
        } catch (GoogleAuthorizationRevokedException ex) {
            log.info("Cached YouTube access token rejected; resolving fresh token accountId={} userId={}",
                    accountId, userId);
            ResolvedToken resolved = resolveOrRenewWithLease(userId, accountId, cachedEncryptedToken);
            return executeWithRevocationGuard(userId, accountId, resolved, action);
        }
    }

    private <T> T executeWithRevocationGuard(
            UUID userId,
            UUID accountId,
            ResolvedToken resolved,
            Function<String, T> action
    ) {
        try {
            return action.apply(resolved.plaintextAccessToken());
        } catch (GoogleAuthorizationRevokedException ex) {
            socialAccountService.markNeedsReauthIfTokenUnchanged(
                    userId,
                    accountId,
                    resolved.encryptedAccessToken(),
                    Instant.now(clock)
            );
            throw ex;
        }
    }

    private ResolvedToken resolveOrRenewWithLease(
            UUID userId,
            UUID accountId,
            String rejectedEncryptedAccessToken
    ) {
        for (int attempt = 0; attempt < maxContentionPolls; attempt++) {
            SocialAccount latest = socialAccountService.getOwnedAccount(userId, accountId);
            validateUsableAccount(latest);

            if (hasFreshDifferentToken(latest, rejectedEncryptedAccessToken)) {
                return new ResolvedToken(
                        tokenEncryptionService.decrypt(latest.getEncryptedAccessToken()),
                        latest.getEncryptedAccessToken()
                );
            }

            Instant now = Instant.now(clock);
            String leaseId = UUID.randomUUID().toString();
            boolean acquired = socialAccountService.tryAcquireRefreshLease(
                    userId,
                    accountId,
                    leaseId,
                    now,
                    now.minus(REFRESH_LEASE_TTL)
            );

            if (acquired) {
                return refreshUnderLease(userId, accountId, leaseId, rejectedEncryptedAccessToken);
            }

            if (attempt + 1 < maxContentionPolls && pollSleepMs > 0L) {
                pauseBetweenPolls();
            }
        }

        throw new SocialIntegrationException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Token refresh is already in progress. Please try again shortly."
        );
    }

    private ResolvedToken refreshUnderLease(
            UUID userId,
            UUID accountId,
            String leaseId,
            String rejectedEncryptedAccessToken
    ) {
        boolean leaseHandedOff = false;
        try {
            SocialAccount current = socialAccountService.getOwnedAccount(userId, accountId);
            if (current.getStatus() == SocialConnectionStatus.DISCONNECTED) {
                socialAccountService.releaseRefreshLease(userId, accountId, leaseId, Instant.now(clock));
                leaseHandedOff = true;
                throw new SocialIntegrationException(
                        HttpStatus.CONFLICT,
                        "Social account is disconnected. Please reconnect your account."
                );
            }
            if (current.getStatus() == SocialConnectionStatus.NEEDS_REAUTH
                    || current.getStatus() == SocialConnectionStatus.REVOKED) {
                if (current.getStatus() == SocialConnectionStatus.REVOKED) {
                    socialAccountService.markNeedsReauthWithLease(userId, accountId, leaseId, Instant.now(clock));
                } else {
                    socialAccountService.releaseRefreshLease(userId, accountId, leaseId, Instant.now(clock));
                }
                leaseHandedOff = true;
                throw new GoogleAuthorizationRevokedException();
            }

            if (hasFreshDifferentToken(current, rejectedEncryptedAccessToken)) {
                socialAccountService.releaseRefreshLease(userId, accountId, leaseId, Instant.now(clock));
                leaseHandedOff = true;
                return new ResolvedToken(
                        tokenEncryptionService.decrypt(current.getEncryptedAccessToken()),
                        current.getEncryptedAccessToken()
                );
            }

            String encryptedRefreshToken = current.getEncryptedRefreshToken();
            if (encryptedRefreshToken == null || encryptedRefreshToken.isBlank()) {
                socialAccountService.markNeedsReauthWithLease(userId, accountId, leaseId, Instant.now(clock));
                leaseHandedOff = true;
                throw new GoogleAuthorizationRevokedException();
            }

            String refreshToken = tokenEncryptionService.decrypt(encryptedRefreshToken);
            GoogleTokenResult renewedTokens;
            try {
                renewedTokens = googleTokenClient.refreshAccessToken(refreshToken);
            } catch (GoogleAuthorizationRevokedException ex) {
                socialAccountService.markNeedsReauthWithLease(userId, accountId, leaseId, Instant.now(clock));
                leaseHandedOff = true;
                throw ex;
            }

            boolean persisted = socialAccountService.completeRefreshWithLease(
                    userId,
                    accountId,
                    leaseId,
                    renewedTokens,
                    Instant.now(clock)
            );
            leaseHandedOff = true;

            if (persisted) {
                SocialAccount updated = socialAccountService.getOwnedAccount(userId, accountId);
                return new ResolvedToken(renewedTokens.accessToken(), updated.getEncryptedAccessToken());
            }

            // Lease expired while this request waited and another instance completed or superseded it.
            SocialAccount superseded = socialAccountService.getOwnedAccount(userId, accountId);
            validateUsableAccount(superseded);
            if (!needsTokenRefresh(superseded)) {
                return new ResolvedToken(
                        tokenEncryptionService.decrypt(superseded.getEncryptedAccessToken()),
                        superseded.getEncryptedAccessToken()
                );
            }
            throw new SocialIntegrationException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Token refresh collided with another request. Please try again."
            );
        } finally {
            if (!leaseHandedOff) {
                socialAccountService.releaseRefreshLease(userId, accountId, leaseId, Instant.now(clock));
            }
        }
    }

    private void validateUsableAccount(SocialAccount account) {
        if (account.getPlatform() != SocialPlatform.YOUTUBE) {
            throw new SocialIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "Operation is not supported for this platform"
            );
        }
        if (account.getStatus() == SocialConnectionStatus.DISCONNECTED) {
            throw new SocialIntegrationException(
                    HttpStatus.CONFLICT,
                    "Social account is disconnected. Please reconnect your account."
            );
        }
        if (account.getStatus() == SocialConnectionStatus.NEEDS_REAUTH
                || account.getStatus() == SocialConnectionStatus.REVOKED) {
            if (account.getStatus() == SocialConnectionStatus.REVOKED) {
                socialAccountService.markNeedsReauth(account.getUserId(), account.getId());
            }
            throw new GoogleAuthorizationRevokedException();
        }
        if (account.getStatus() != SocialConnectionStatus.ACTIVE) {
            throw new SocialIntegrationException(
                    HttpStatus.CONFLICT,
                    "Social account is not active. Please reconnect your account."
            );
        }
        if (account.getEncryptedAccessToken() == null || account.getEncryptedAccessToken().isBlank()) {
            socialAccountService.markNeedsReauth(account.getUserId(), account.getId());
            throw new GoogleAuthorizationRevokedException();
        }
    }

    private boolean hasFreshDifferentToken(SocialAccount account, String rejectedEncryptedAccessToken) {
        if (needsTokenRefresh(account)) {
            return false;
        }
        if (rejectedEncryptedAccessToken == null) {
            return true;
        }
        return !rejectedEncryptedAccessToken.equals(account.getEncryptedAccessToken());
    }

    private boolean needsTokenRefresh(SocialAccount account) {
        Instant expiresAt = account.getTokenExpiresAt();
        if (expiresAt == null) {
            return true;
        }
        Instant threshold = Instant.now(clock).plus(EXPIRY_SAFETY_BUFFER);
        return !expiresAt.isAfter(threshold);
    }

    private void pauseBetweenPolls() {
        try {
            Thread.sleep(pollSleepMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new SocialIntegrationException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Interrupted while waiting for token refresh"
            );
        }
    }

    private record ResolvedToken(
            String plaintextAccessToken,
            String encryptedAccessToken
    ) {
    }
}
