package com.crewmate.content.repository;

import com.crewmate.content.entity.OutboxEvent;
import com.crewmate.content.entity.OutboxStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Repository for managing transactional outbox events with non-blocking lock claiming
 * ({@code FOR UPDATE SKIP LOCKED}) and conditional state transitions.
 */
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    String SKIP_LOCKED_TIMEOUT = "-2";

    boolean existsByDedupeKey(String dedupeKey);

    @Query("""
            SELECT e.id FROM OutboxEvent e
            WHERE e.status = :status
              AND e.nextAttemptAt <= :now
              AND e.retryCount < :maxRetries
            ORDER BY e.nextAttemptAt ASC, e.createdAt ASC
            """)
    List<UUID> findDueCandidateIds(
            @Param("status") OutboxStatus status,
            @Param("now") Instant now,
            @Param("maxRetries") int maxRetries,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED_TIMEOUT))
    @Query("""
            SELECT e FROM OutboxEvent e
            WHERE e.id IN :ids
              AND e.status = :status
              AND e.nextAttemptAt <= :now
              AND e.retryCount < :maxRetries
            """)
    List<OutboxEvent> findDueForProcessing(
            @Param("ids") List<UUID> ids,
            @Param("status") OutboxStatus status,
            @Param("now") Instant now,
            @Param("maxRetries") int maxRetries
    );

    @Query("""
            SELECT e.id FROM OutboxEvent e
            WHERE e.status = :processingStatus
              AND e.processingStartedAt IS NOT NULL
              AND e.processingStartedAt < :staleBefore
            ORDER BY e.processingStartedAt ASC
            """)
    List<UUID> findStaleCandidateIds(
            @Param("processingStatus") OutboxStatus processingStatus,
            @Param("staleBefore") Instant staleBefore,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED_TIMEOUT))
    @Query("""
            SELECT e FROM OutboxEvent e
            WHERE e.id IN :ids
              AND e.status = :processingStatus
              AND e.processingStartedAt IS NOT NULL
              AND e.processingStartedAt < :staleBefore
            """)
    List<OutboxEvent> findStaleProcessing(
            @Param("ids") List<UUID> ids,
            @Param("processingStatus") OutboxStatus processingStatus,
            @Param("staleBefore") Instant staleBefore
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE OutboxEvent e
            SET e.status = :publishedStatus,
                e.publishedAt = :publishedAt,
                e.processingStartedAt = null,
                e.lastError = null
            WHERE e.id = :id
              AND e.status = :expectedStatus
              AND e.retryCount = :expectedRetryCount
              AND e.processingStartedAt = :expectedProcessingStartedAt
            """)
    int markPublishedIfClaimed(
            @Param("id") UUID id,
            @Param("expectedStatus") OutboxStatus expectedStatus,
            @Param("expectedRetryCount") int expectedRetryCount,
            @Param("expectedProcessingStartedAt") Instant expectedProcessingStartedAt,
            @Param("publishedStatus") OutboxStatus publishedStatus,
            @Param("publishedAt") Instant publishedAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE OutboxEvent e
            SET e.status = :publishedStatus,
                e.publishedAt = :publishedAt,
                e.processingStartedAt = null,
                e.lastError = null
            WHERE e.id = :id
              AND e.status = :expectedStatus
            """)
    int markPublishedIfStatus(
            @Param("id") UUID id,
            @Param("expectedStatus") OutboxStatus expectedStatus,
            @Param("publishedStatus") OutboxStatus publishedStatus,
            @Param("publishedAt") Instant publishedAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE OutboxEvent e
            SET e.status = :nextStatus,
                e.retryCount = :nextRetryCount,
                e.nextAttemptAt = :nextAttemptAt,
                e.processingStartedAt = null,
                e.lastError = :lastError
            WHERE e.id = :id
              AND e.status = :expectedStatus
              AND e.retryCount = :expectedRetryCount
              AND e.processingStartedAt = :expectedProcessingStartedAt
            """)
    int markFailedIfClaimed(
            @Param("id") UUID id,
            @Param("expectedStatus") OutboxStatus expectedStatus,
            @Param("expectedRetryCount") int expectedRetryCount,
            @Param("expectedProcessingStartedAt") Instant expectedProcessingStartedAt,
            @Param("nextStatus") OutboxStatus nextStatus,
            @Param("nextRetryCount") int nextRetryCount,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("lastError") String lastError
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE OutboxEvent e
            SET e.status = :nextStatus,
                e.retryCount = :nextRetryCount,
                e.nextAttemptAt = :nextAttemptAt,
                e.processingStartedAt = null,
                e.lastError = :lastError
            WHERE e.id = :id
              AND e.status = :expectedStatus
              AND e.retryCount = :expectedRetryCount
            """)
    int markFailedIfStatusAndRetryCount(
            @Param("id") UUID id,
            @Param("expectedStatus") OutboxStatus expectedStatus,
            @Param("expectedRetryCount") int expectedRetryCount,
            @Param("nextStatus") OutboxStatus nextStatus,
            @Param("nextRetryCount") int nextRetryCount,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("lastError") String lastError
    );
}
