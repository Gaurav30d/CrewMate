package com.crewmate.social.service;

import com.crewmate.social.config.GoogleOAuthConfig;
import com.crewmate.social.config.GoogleOAuthProperties;
import com.crewmate.social.crypto.PkceUtils;
import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.dto.YouTubeOAuthConnectionResponse;
import com.crewmate.social.entity.OAuthTransaction;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.repository.OAuthTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates YouTube OAuth 2.0 Authorization Code Flow initiation with PKCE.
 */
@Service
public class YouTubeOAuthService {

    public static final String GOOGLE_AUTHORIZATION_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";
    public static final String YOUTUBE_SCOPES =
            "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly";
    public static final Duration TRANSACTION_TTL = Duration.ofMinutes(10);

    private static final String INVALID_OR_EXPIRED_STATE_MESSAGE =
            "Invalid or expired OAuth authorization state";
    private static final Logger log = LoggerFactory.getLogger(YouTubeOAuthService.class);

    private final GoogleOAuthProperties googleOAuthProperties;
    private final OAuthTransactionRepository oauthTransactionRepository;
    private final TokenEncryptionService tokenEncryptionService;
    private final GoogleTokenClient googleTokenClient;
    private final YouTubeChannelClient youTubeChannelClient;
    private final SocialAccountService socialAccountService;
    private final Clock clock;

    public YouTubeOAuthService(
            GoogleOAuthProperties googleOAuthProperties,
            OAuthTransactionRepository oauthTransactionRepository,
            TokenEncryptionService tokenEncryptionService,
            GoogleTokenClient googleTokenClient,
            YouTubeChannelClient youTubeChannelClient,
            SocialAccountService socialAccountService,
            Clock clock
    ) {
        this.googleOAuthProperties = googleOAuthProperties;
        this.oauthTransactionRepository = oauthTransactionRepository;
        this.tokenEncryptionService = tokenEncryptionService;
        this.googleTokenClient = googleTokenClient;
        this.youTubeChannelClient = youTubeChannelClient;
        this.socialAccountService = socialAccountService;
        this.clock = clock;
    }

    /**
     * Creates a short-lived, single-use pending OAuth transaction for {@code userId}
     * and returns Google's OAuth 2.0 authorization URI with PKCE S256 parameters.
     */
    @Transactional
    public URI initiateAuthorization(UUID userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Authenticated user ID is required");
        }
        GoogleOAuthConfig.requireConfigured(googleOAuthProperties);

        String rawState = PkceUtils.generateState();
        String codeVerifier = PkceUtils.generateCodeVerifier();
        String codeChallenge = PkceUtils.deriveCodeChallenge(codeVerifier);
        String stateHash = PkceUtils.hashState(rawState);
        String encryptedVerifier = tokenEncryptionService.encrypt(codeVerifier);

        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(TRANSACTION_TTL);

        OAuthTransaction transaction = new OAuthTransaction();
        transaction.setUserId(userId);
        transaction.setPlatform(SocialPlatform.YOUTUBE);
        transaction.setStateHash(stateHash);
        transaction.setEncryptedCodeVerifier(encryptedVerifier);
        transaction.setCreatedAt(now);
        transaction.setExpiresAt(expiresAt);
        transaction.setConsumedAt(null);

        OAuthTransaction saved = oauthTransactionRepository.saveAndFlush(transaction);
        log.info("Initiated YouTube OAuth authorization transactionId={} userId={}", saved.getId(), userId);

        Map<String, String> queryParams = Map.of(
                "clientId", googleOAuthProperties.clientId().trim(),
                "redirectUri", googleOAuthProperties.redirectUri().trim(),
                "responseType", "code",
                "scope", YOUTUBE_SCOPES,
                "state", rawState,
                "codeChallenge", codeChallenge,
                "codeChallengeMethod", "S256",
                "accessType", "offline",
                "prompt", "consent"
        );

        return UriComponentsBuilder.fromUriString(GOOGLE_AUTHORIZATION_ENDPOINT)
                .queryParam("client_id", "{clientId}")
                .queryParam("redirect_uri", "{redirectUri}")
                .queryParam("response_type", "{responseType}")
                .queryParam("scope", "{scope}")
                .queryParam("state", "{state}")
                .queryParam("code_challenge", "{codeChallenge}")
                .queryParam("code_challenge_method", "{codeChallengeMethod}")
                .queryParam("access_type", "{accessType}")
                .queryParam("prompt", "{prompt}")
                .encode(StandardCharsets.UTF_8)
                .buildAndExpand(queryParams)
                .toUri();
    }

    /**
     * Completes the Google OAuth 2.0 callback by atomically consuming the pending transaction,
     * exchanging the authorization code using the decrypted PKCE verifier, retrieving the
     * creator's YouTube channel, and persisting encrypted credentials.
     *
     * <p>Deliberately non-transactional so database locks are never held open during Google HTTP calls.
     */
    public YouTubeOAuthConnectionResponse handleCallback(String code, String state, String error) {
        GoogleOAuthConfig.requireConfigured(googleOAuthProperties);
        if (error != null && !error.isBlank()) {
            consumeMatchingStateIfPresent(state);
            throw new OAuthCallbackException(
                    HttpStatus.BAD_REQUEST,
                    "YouTube authorization was denied or cancelled"
            );
        }

        if (state == null || state.isBlank()) {
            throw new OAuthCallbackException(HttpStatus.BAD_REQUEST, "OAuth state parameter is required");
        }
        if (code == null || code.isBlank()) {
            throw new OAuthCallbackException(HttpStatus.BAD_REQUEST, "Authorization code is required");
        }

        OAuthTransaction consumedTransaction = validateAndConsumeTransaction(state);
        String codeVerifier = tokenEncryptionService.decrypt(consumedTransaction.getEncryptedCodeVerifier());

        GoogleTokenResult tokenResult = googleTokenClient.exchangeAuthorizationCode(code, codeVerifier);
        YouTubeChannelInfo channelInfo = youTubeChannelClient.fetchAuthenticatedChannel(tokenResult.accessToken());

        return socialAccountService.connectYouTubeAccount(
                consumedTransaction.getUserId(),
                channelInfo,
                tokenResult
        );
    }

    private OAuthTransaction validateAndConsumeTransaction(String rawState) {
        String stateHash = PkceUtils.hashState(rawState);
        OAuthTransaction transaction = oauthTransactionRepository
                .findByStateHashAndPlatform(stateHash, SocialPlatform.YOUTUBE)
                .orElseThrow(() -> new OAuthCallbackException(
                        HttpStatus.BAD_REQUEST,
                        INVALID_OR_EXPIRED_STATE_MESSAGE
                ));

        Instant now = Instant.now(clock);
        if (!PkceUtils.constantTimeEquals(transaction.getStateHash(), stateHash)
                || transaction.isConsumed()
                || transaction.isExpired(now)) {
            throw new OAuthCallbackException(HttpStatus.BAD_REQUEST, INVALID_OR_EXPIRED_STATE_MESSAGE);
        }

        int updatedRows = oauthTransactionRepository.consumeIfValid(transaction.getId(), now, now);
        if (updatedRows != 1) {
            throw new OAuthCallbackException(HttpStatus.BAD_REQUEST, INVALID_OR_EXPIRED_STATE_MESSAGE);
        }

        log.info(
                "Consumed YouTube OAuth transaction transactionId={} userId={}",
                transaction.getId(),
                transaction.getUserId()
        );
        return transaction;
    }

    private void consumeMatchingStateIfPresent(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            return;
        }
        String stateHash = PkceUtils.hashState(rawState);
        Instant now = Instant.now(clock);
        oauthTransactionRepository.findByStateHashAndPlatform(stateHash, SocialPlatform.YOUTUBE)
                .filter(tx -> PkceUtils.constantTimeEquals(tx.getStateHash(), stateHash))
                .filter(tx -> !tx.isConsumed() && !tx.isExpired(now))
                .ifPresent(tx -> oauthTransactionRepository.consumeIfValid(tx.getId(), now, now));
    }
}
