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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Orchestrates YouTube account refresh requests using stored encrypted OAuth credentials.
 *
 * <p>Deliberately non-transactional so database connections are never held open during Google API calls
 * and {@code NEEDS_REAUTH} status updates remain committed even when an error response is returned.
 */
@Service
public class SocialAccountRefreshService {

    private static final Duration EXPIRY_SAFETY_BUFFER = Duration.ofSeconds(60);
    private static final Logger log = LoggerFactory.getLogger(SocialAccountRefreshService.class);

    private final SocialAccountService socialAccountService;
    private final TokenEncryptionService tokenEncryptionService;
    private final GoogleTokenClient googleTokenClient;
    private final YouTubeChannelClient youTubeChannelClient;
    private final Clock clock;

    public SocialAccountRefreshService(
            SocialAccountService socialAccountService,
            TokenEncryptionService tokenEncryptionService,
            GoogleTokenClient googleTokenClient,
            YouTubeChannelClient youTubeChannelClient,
            Clock clock
    ) {
        this.socialAccountService = socialAccountService;
        this.tokenEncryptionService = tokenEncryptionService;
        this.googleTokenClient = googleTokenClient;
        this.youTubeChannelClient = youTubeChannelClient;
        this.clock = clock;
    }

    /**
     * Refreshes YouTube channel metadata for an authenticated user's connected account,
     * refreshing an expired or revoked access token via the stored refresh token when needed.
     */
    public SocialAccountResponse refreshAccount(UUID userId, UUID accountId) {
        SocialAccount account = socialAccountService.getOwnedAccount(userId, accountId);

        if (account.getPlatform() != SocialPlatform.YOUTUBE) {
            throw new SocialIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "Account refresh is not supported for this platform"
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
                socialAccountService.markNeedsReauth(userId, accountId);
            }
            throw new GoogleAuthorizationRevokedException();
        }

        if (account.getEncryptedAccessToken() == null || account.getEncryptedAccessToken().isBlank()) {
            socialAccountService.markNeedsReauth(userId, accountId);
            throw new GoogleAuthorizationRevokedException();
        }

        if (needsTokenRefresh(account)) {
            return refreshTokenAndFetchChannel(userId, accountId, account.getEncryptedRefreshToken());
        }

        String accessToken = tokenEncryptionService.decrypt(account.getEncryptedAccessToken());
        try {
            YouTubeChannelInfo channelInfo = youTubeChannelClient.fetchAuthenticatedChannelForRefresh(accessToken);
            log.info("Refreshed YouTube account details using active token accountId={} userId={}", accountId, userId);
            return socialAccountService.updateRefreshedChannelDetails(userId, accountId, channelInfo);
        } catch (GoogleAuthorizationRevokedException ex) {
            log.info("Cached YouTube access token rejected; attempting refresh grant accountId={} userId={}",
                    accountId, userId);
            return refreshTokenAndFetchChannel(userId, accountId, account.getEncryptedRefreshToken());
        }
    }

    private SocialAccountResponse refreshTokenAndFetchChannel(
            UUID userId,
            UUID accountId,
            String encryptedRefreshToken
    ) {
        if (encryptedRefreshToken == null || encryptedRefreshToken.isBlank()) {
            socialAccountService.markNeedsReauth(userId, accountId);
            throw new GoogleAuthorizationRevokedException();
        }

        String refreshToken = tokenEncryptionService.decrypt(encryptedRefreshToken);

        GoogleTokenResult refreshedTokens;
        try {
            refreshedTokens = googleTokenClient.refreshAccessToken(refreshToken);
        } catch (GoogleAuthorizationRevokedException ex) {
            socialAccountService.markNeedsReauth(userId, accountId);
            throw ex;
        }

        socialAccountService.updateRefreshedTokens(userId, accountId, refreshedTokens);

        try {
            YouTubeChannelInfo channelInfo =
                    youTubeChannelClient.fetchAuthenticatedChannelForRefresh(refreshedTokens.accessToken());
            log.info("Refreshed YouTube account details after token renewal accountId={} userId={}",
                    accountId, userId);
            return socialAccountService.updateRefreshedChannelDetails(userId, accountId, channelInfo);
        } catch (GoogleAuthorizationRevokedException ex) {
            socialAccountService.markNeedsReauth(userId, accountId);
            throw ex;
        }
    }

    private boolean needsTokenRefresh(SocialAccount account) {
        Instant expiresAt = account.getTokenExpiresAt();
        if (expiresAt == null) {
            return true;
        }
        Instant threshold = Instant.now(clock).plus(EXPIRY_SAFETY_BUFFER);
        return !expiresAt.isAfter(threshold);
    }
}
