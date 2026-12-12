package com.crewmate.social.repository;

import com.crewmate.social.entity.OAuthTransaction;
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
 * Repository for managing short-lived {@link OAuthTransaction} records.
 */
public interface OAuthTransactionRepository extends JpaRepository<OAuthTransaction, UUID> {

    Optional<OAuthTransaction> findByStateHash(String stateHash);

    Optional<OAuthTransaction> findByStateHashAndPlatform(String stateHash, SocialPlatform platform);

    List<OAuthTransaction> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    /**
     * Atomically consumes an unexpired, unconsumed OAuth transaction so concurrent callbacks cannot reuse it.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE OAuthTransaction t
            SET t.consumedAt = :consumedAt
            WHERE t.id = :id
              AND t.consumedAt IS NULL
              AND t.expiresAt > :now
            """)
    int consumeIfValid(
            @Param("id") UUID id,
            @Param("consumedAt") Instant consumedAt,
            @Param("now") Instant now
    );
}
