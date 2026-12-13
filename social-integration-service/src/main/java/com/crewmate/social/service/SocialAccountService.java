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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages persistence and reconnection updates for connected {@link SocialAccount} records.
 */
@Service
public class SocialAccountService {

    private static final Logger log = LoggerFactory.getLogger(SocialAccountService.class);

    private final SocialAccountRepository socialAccountRepository;
    private final TokenEncryptionService tokenEncryptionService;

    public SocialAccountService(
            SocialAccountRepository socialAccountRepository,
            TokenEncryptionService tokenEncryptionService
    ) {
        this.socialAccountRepository = socialAccountRepository;
        this.tokenEncryptionService = tokenEncryptionService;
    }

    /**
     * Saves a newly connected YouTube channel or updates the existing connection for the same user.
     * Preserves any previously stored encrypted refresh token if Google omits one during reconnection.
     */
    @Transactional
    public YouTubeOAuthConnectionResponse connectYouTubeAccount(
            UUID userId,
            YouTubeChannelInfo channel,
            GoogleTokenResult tokenResult
    ) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required");
        }
        if (channel == null || channel.channelId() == null || channel.channelId().isBlank()) {
            throw new IllegalArgumentException("YouTube channel information is required");
        }
        if (tokenResult == null || tokenResult.accessToken() == null || tokenResult.accessToken().isBlank()) {
            throw new IllegalArgumentException("OAuth token result is required");
        }

        String encryptedAccessToken = tokenEncryptionService.encrypt(tokenResult.accessToken());

        Optional<SocialAccount> existingOpt = socialAccountRepository.findByUserIdAndPlatformAndExternalAccountId(
                userId,
                SocialPlatform.YOUTUBE,
                channel.channelId()
        );

        String resolvedEncryptedRefreshToken = resolveEncryptedRefreshToken(
                tokenResult.refreshToken(),
                existingOpt.map(SocialAccount::getEncryptedRefreshToken).orElse(null)
        );

        SocialAccount account = existingOpt.orElseGet(() -> {
            SocialAccount created = new SocialAccount();
            created.setUserId(userId);
            created.setPlatform(SocialPlatform.YOUTUBE);
            created.setExternalAccountId(channel.channelId());
            return created;
        });

        account.setExternalAccountName(channel.channelName());
        account.setExternalAccountUrl(channel.channelUrl());
        account.setEncryptedAccessToken(encryptedAccessToken);
        account.setEncryptedRefreshToken(resolvedEncryptedRefreshToken);
        account.setTokenExpiresAt(tokenResult.expiresAt());
        account.setGrantedScopes(tokenResult.grantedScopes() != null ? tokenResult.grantedScopes() : "");
        account.setStatus(SocialConnectionStatus.ACTIVE);
        account.setTokenRefreshLockId(null);
        account.setTokenRefreshStartedAt(null);

        SocialAccount saved = socialAccountRepository.saveAndFlush(account);
        log.info(
                "Connected YouTube social account accountId={} userId={} externalAccountId={} reconnected={}",
                saved.getId(),
                userId,
                saved.getExternalAccountId(),
                existingOpt.isPresent()
        );

        return new YouTubeOAuthConnectionResponse(
                true,
                saved.getPlatform(),
                saved.getId(),
                saved.getExternalAccountId(),
                saved.getExternalAccountName(),
                saved.getExternalAccountUrl(),
                saved.getStatus()
        );
    }

    /**
     * Lists connected social accounts owned strictly by {@code userId}, optionally filtered by platform.
     */
    @Transactional(readOnly = true)
    public List<SocialAccountResponse> listAccounts(UUID userId, SocialPlatform platform) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required");
        }
        List<SocialAccount> accounts = platform == null
                ? socialAccountRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
                : socialAccountRepository.findAllByUserIdAndPlatformOrderByCreatedAtDesc(userId, platform);
        return accounts.stream()
                .map(SocialAccountService::toAccountResponse)
                .toList();
    }

    /**
     * Retrieves a single connected social account owned by {@code userId}.
     */
    @Transactional(readOnly = true)
    public SocialAccountResponse getAccount(UUID userId, UUID accountId) {
        return toAccountResponse(findOwnedAccount(userId, accountId));
    }

    /**
     * Loads a user-owned {@link SocialAccount} entity for internal refresh orchestration.
     */
    @Transactional(readOnly = true)
    public SocialAccount getOwnedAccount(UUID userId, UUID accountId) {
        return findOwnedAccount(userId, accountId);
    }

    /**
     * Encrypts and persists renewed OAuth tokens while preserving any existing refresh token if omitted.
     */
    @Transactional
    public void updateRefreshedTokens(UUID userId, UUID accountId, GoogleTokenResult tokenResult) {
        SocialAccount account = findOwnedAccount(userId, accountId);
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt(tokenResult.accessToken()));
        account.setEncryptedRefreshToken(resolveEncryptedRefreshToken(
                tokenResult.refreshToken(),
                account.getEncryptedRefreshToken()
        ));
        account.setTokenExpiresAt(tokenResult.expiresAt());
        if (tokenResult.grantedScopes() != null && !tokenResult.grantedScopes().isBlank()) {
            account.setGrantedScopes(tokenResult.grantedScopes());
        }
        account.setStatus(SocialConnectionStatus.ACTIVE);
        socialAccountRepository.saveAndFlush(account);
    }

    /**
     * Persists refreshed channel metadata retrieved from YouTube Data API v3.
     */
    @Transactional
    public SocialAccountResponse updateRefreshedChannelDetails(
            UUID userId,
            UUID accountId,
            YouTubeChannelInfo channelInfo
    ) {
        SocialAccount account = findOwnedAccount(userId, accountId);
        account.setExternalAccountName(channelInfo.channelName());
        account.setExternalAccountUrl(channelInfo.channelUrl());
        account.setStatus(SocialConnectionStatus.ACTIVE);
        // Ensure updatedAt advances on every successful refresh even when channel metadata is unchanged.
        account.setUpdatedAt(java.time.Instant.now());
        SocialAccount saved = socialAccountRepository.saveAndFlush(account);
        return toAccountResponse(saved);
    }

    /**
     * Attempts to claim a short-lived DB refresh lease for an ACTIVE account.
     */
    @Transactional
    public boolean tryAcquireRefreshLease(
            UUID userId,
            UUID accountId,
            String leaseId,
            Instant now,
            Instant staleBefore
    ) {
        return socialAccountRepository.acquireRefreshLease(
                accountId,
                userId,
                SocialConnectionStatus.ACTIVE,
                leaseId,
                now,
                staleBefore
        ) == 1;
    }

    /**
     * Atomically saves renewed encrypted credentials only if {@code leaseId} still holds the active lease.
     */
    @Transactional
    public boolean completeRefreshWithLease(
            UUID userId,
            UUID accountId,
            String leaseId,
            GoogleTokenResult tokenResult,
            Instant now
    ) {
        String encryptedAccessToken = tokenEncryptionService.encrypt(tokenResult.accessToken());
        String encryptedRefreshToken =
                tokenResult.refreshToken() != null && !tokenResult.refreshToken().isBlank()
                        ? tokenEncryptionService.encrypt(tokenResult.refreshToken())
                        : null;
        String grantedScopes =
                tokenResult.grantedScopes() != null && !tokenResult.grantedScopes().isBlank()
                        ? tokenResult.grantedScopes().trim()
                        : null;

        int updated = socialAccountRepository.completeRefreshWithLease(
                accountId,
                userId,
                leaseId,
                encryptedAccessToken,
                encryptedRefreshToken,
                tokenResult.expiresAt(),
                grantedScopes,
                SocialConnectionStatus.ACTIVE,
                now
        );
        if (updated == 0) {
            log.warn("Skipped saving refreshed tokens because lease was no longer held accountId={} userId={}",
                    accountId, userId);
            return false;
        }
        return true;
    }

    /**
     * Transitions the account to NEEDS_REAUTH only if {@code leaseId} still holds the active lease.
     */
    @Transactional
    public boolean markNeedsReauthWithLease(UUID userId, UUID accountId, String leaseId, Instant now) {
        int updated = socialAccountRepository.markNeedsReauthWithLease(
                accountId,
                userId,
                leaseId,
                SocialConnectionStatus.NEEDS_REAUTH,
                now
        );
        if (updated == 1) {
            log.warn("Marked social account NEEDS_REAUTH under lease accountId={} userId={}", accountId, userId);
            return true;
        }
        return false;
    }

    /**
     * Releases a refresh lease without modifying stored tokens or connection status.
     */
    @Transactional
    public void releaseRefreshLease(UUID userId, UUID accountId, String leaseId, Instant now) {
        socialAccountRepository.releaseRefreshLease(accountId, userId, leaseId, now);
    }

    /**
     * Transitions to NEEDS_REAUTH only if no newer refresh replaced the rejected access token.
     */
    @Transactional
    public boolean markNeedsReauthIfTokenUnchanged(
            UUID userId,
            UUID accountId,
            String expectedEncryptedAccessToken,
            Instant now
    ) {
        int updated = socialAccountRepository.markNeedsReauthIfTokenUnchanged(
                accountId,
                userId,
                expectedEncryptedAccessToken,
                SocialConnectionStatus.NEEDS_REAUTH,
                now
        );
        if (updated == 1) {
            log.warn("Marked social account NEEDS_REAUTH accountId={} userId={}", accountId, userId);
            return true;
        }
        return false;
    }

    /**
     * Marks a connected account as {@link SocialConnectionStatus#NEEDS_REAUTH} when authorization fails.
     */
    @Transactional
    public void markNeedsReauth(UUID userId, UUID accountId) {
        SocialAccount account = findOwnedAccount(userId, accountId);
        account.setStatus(SocialConnectionStatus.NEEDS_REAUTH);
        account.setTokenRefreshLockId(null);
        account.setTokenRefreshStartedAt(null);
        socialAccountRepository.saveAndFlush(account);
        log.warn("Marked social account NEEDS_REAUTH accountId={} userId={}", accountId, userId);
    }

    private SocialAccount findOwnedAccount(UUID userId, UUID accountId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required");
        }
        if (accountId == null) {
            throw new ResourceNotFoundException("Social account not found");
        }
        return socialAccountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Social account not found"));
    }

    private String resolveEncryptedRefreshToken(
            String incomingRefreshToken,
            String existingEncryptedRefreshToken
    ) {
        if (incomingRefreshToken != null && !incomingRefreshToken.isBlank()) {
            return tokenEncryptionService.encrypt(incomingRefreshToken);
        }
        return existingEncryptedRefreshToken;
    }

    private static SocialAccountResponse toAccountResponse(SocialAccount account) {
        return new SocialAccountResponse(
                account.getId(),
                account.getPlatform(),
                account.getExternalAccountId(),
                account.getExternalAccountName(),
                account.getExternalAccountUrl(),
                account.getStatus(),
                parseGrantedScopes(account.getGrantedScopes()),
                account.getTokenExpiresAt(),
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }

    private static List<String> parseGrantedScopes(String grantedScopes) {
        if (grantedScopes == null || grantedScopes.isBlank()) {
            return List.of();
        }
        return Arrays.stream(grantedScopes.trim().split("\\s+"))
                .filter(scope -> !scope.isBlank())
                .toList();
    }
}
