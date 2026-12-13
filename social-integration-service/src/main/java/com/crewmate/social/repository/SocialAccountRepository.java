package com.crewmate.social.repository;

import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link SocialAccount} records scoped to the owning CrewMate user.
 */
public interface SocialAccountRepository extends JpaRepository<SocialAccount, UUID> {

    List<SocialAccount> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    List<SocialAccount> findAllByUserIdAndPlatformOrderByCreatedAtDesc(UUID userId, SocialPlatform platform);

    List<SocialAccount> findAllByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, SocialConnectionStatus status);

    Optional<SocialAccount> findByIdAndUserId(UUID id, UUID userId);

    Optional<SocialAccount> findByUserIdAndPlatformAndExternalAccountId(
            UUID userId,
            SocialPlatform platform,
            String externalAccountId
    );

    boolean existsByUserIdAndPlatformAndExternalAccountId(
            UUID userId,
            SocialPlatform platform,
            String externalAccountId
    );

    long deleteByIdAndUserId(UUID id, UUID userId);

    /**
     * Atomically claims a short-lived refresh lease for an ACTIVE account if unheld or expired.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SocialAccount a
            SET a.tokenRefreshLockId = :leaseId,
                a.tokenRefreshStartedAt = :now,
                a.updatedAt = :now
            WHERE a.id = :accountId
              AND a.userId = :userId
              AND a.status = :activeStatus
              AND (a.tokenRefreshLockId IS NULL OR a.tokenRefreshStartedAt < :staleBefore)
            """)
    int acquireRefreshLease(
            @Param("accountId") UUID accountId,
            @Param("userId") UUID userId,
            @Param("activeStatus") SocialConnectionStatus activeStatus,
            @Param("leaseId") String leaseId,
            @Param("now") Instant now,
            @Param("staleBefore") Instant staleBefore
    );

    /**
     * Atomically stores renewed encrypted tokens and releases the lease only if still held by {@code leaseId}.
     * Null {@code encryptedRefreshToken} / {@code grantedScopes} preserve existing stored values.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SocialAccount a
            SET a.encryptedAccessToken = :encryptedAccessToken,
                a.encryptedRefreshToken = COALESCE(:encryptedRefreshToken, a.encryptedRefreshToken),
                a.tokenExpiresAt = :tokenExpiresAt,
                a.grantedScopes = COALESCE(:grantedScopes, a.grantedScopes),
                a.status = :activeStatus,
                a.tokenRefreshLockId = NULL,
                a.tokenRefreshStartedAt = NULL,
                a.updatedAt = :now
            WHERE a.id = :accountId
              AND a.userId = :userId
              AND a.tokenRefreshLockId = :leaseId
            """)
    int completeRefreshWithLease(
            @Param("accountId") UUID accountId,
            @Param("userId") UUID userId,
            @Param("leaseId") String leaseId,
            @Param("encryptedAccessToken") String encryptedAccessToken,
            @Param("encryptedRefreshToken") String encryptedRefreshToken,
            @Param("tokenExpiresAt") Instant tokenExpiresAt,
            @Param("grantedScopes") String grantedScopes,
            @Param("activeStatus") SocialConnectionStatus activeStatus,
            @Param("now") Instant now
    );

    /**
     * Atomically transitions status to NEEDS_REAUTH and clears the lease only if still held by {@code leaseId}.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SocialAccount a
            SET a.status = :needsReauthStatus,
                a.tokenRefreshLockId = NULL,
                a.tokenRefreshStartedAt = NULL,
                a.updatedAt = :now
            WHERE a.id = :accountId
              AND a.userId = :userId
              AND a.tokenRefreshLockId = :leaseId
            """)
    int markNeedsReauthWithLease(
            @Param("accountId") UUID accountId,
            @Param("userId") UUID userId,
            @Param("leaseId") String leaseId,
            @Param("needsReauthStatus") SocialConnectionStatus needsReauthStatus,
            @Param("now") Instant now
    );

    /**
     * Releases a refresh lease without modifying tokens or status (e.g. after a transient upstream error).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SocialAccount a
            SET a.tokenRefreshLockId = NULL,
                a.tokenRefreshStartedAt = NULL,
                a.updatedAt = :now
            WHERE a.id = :accountId
              AND a.userId = :userId
              AND a.tokenRefreshLockId = :leaseId
            """)
    int releaseRefreshLease(
            @Param("accountId") UUID accountId,
            @Param("userId") UUID userId,
            @Param("leaseId") String leaseId,
            @Param("now") Instant now
    );

    /**
     * Transitions to NEEDS_REAUTH only if the encrypted access token matches what failed authorization
     * and no newer refresh lease is active.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SocialAccount a
            SET a.status = :needsReauthStatus,
                a.updatedAt = :now
            WHERE a.id = :accountId
              AND a.userId = :userId
              AND a.encryptedAccessToken = :expectedEncryptedAccessToken
              AND a.tokenRefreshLockId IS NULL
            """)
    int markNeedsReauthIfTokenUnchanged(
            @Param("accountId") UUID accountId,
            @Param("userId") UUID userId,
            @Param("expectedEncryptedAccessToken") String expectedEncryptedAccessToken,
            @Param("needsReauthStatus") SocialConnectionStatus needsReauthStatus,
            @Param("now") Instant now
    );
}
