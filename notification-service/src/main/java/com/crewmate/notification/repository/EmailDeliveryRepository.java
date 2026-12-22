package com.crewmate.notification.repository;

import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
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
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link EmailDelivery} outbox records with non-blocking
 * {@code FOR UPDATE SKIP LOCKED} claiming and conditional state transitions.
 */
public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, UUID> {

    String SKIP_LOCKED_TIMEOUT = "-2";

    boolean existsByEventId(UUID eventId);

    Optional<EmailDelivery> findByEventId(UUID eventId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailDelivery e
            SET e.status = :expiredStatus,
                e.lastError = :reason
            WHERE e.status = :pendingStatus
              AND e.createdAt < :createdBefore
            """)
    int expirePendingCreatedBefore(
            @Param("pendingStatus") EmailDeliveryStatus pendingStatus,
            @Param("createdBefore") Instant createdBefore,
            @Param("expiredStatus") EmailDeliveryStatus expiredStatus,
            @Param("reason") String reason
    );

    @Query("""
            SELECT e.id FROM EmailDelivery e
            WHERE e.status = :status
              AND e.nextAttemptAt <= :now
              AND e.retryCount < :maxRetries
            ORDER BY e.nextAttemptAt ASC, e.createdAt ASC
            """)
    List<UUID> findDueCandidateIds(
            @Param("status") EmailDeliveryStatus status,
            @Param("now") Instant now,
            @Param("maxRetries") int maxRetries,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED_TIMEOUT))
    @Query("""
            SELECT e FROM EmailDelivery e
            WHERE e.id IN :ids
              AND e.status = :status
              AND e.nextAttemptAt <= :now
              AND e.retryCount < :maxRetries
            """)
    List<EmailDelivery> findDueForProcessing(
            @Param("ids") List<UUID> ids,
            @Param("status") EmailDeliveryStatus status,
            @Param("now") Instant now,
            @Param("maxRetries") int maxRetries
    );

    @Query("""
            SELECT e.id FROM EmailDelivery e
            WHERE e.status = :processingStatus
              AND e.processingStartedAt IS NOT NULL
              AND e.processingStartedAt < :staleBefore
            ORDER BY e.processingStartedAt ASC
            """)
    List<UUID> findStaleCandidateIds(
            @Param("processingStatus") EmailDeliveryStatus processingStatus,
            @Param("staleBefore") Instant staleBefore,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED_TIMEOUT))
    @Query("""
            SELECT e FROM EmailDelivery e
            WHERE e.id IN :ids
              AND e.status = :processingStatus
              AND e.processingStartedAt IS NOT NULL
              AND e.processingStartedAt < :staleBefore
            """)
    List<EmailDelivery> findStaleProcessing(
            @Param("ids") List<UUID> ids,
            @Param("processingStatus") EmailDeliveryStatus processingStatus,
            @Param("staleBefore") Instant staleBefore
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailDelivery e
            SET e.recipientEmail = :recipientEmail
            WHERE e.id = :id
              AND e.status = :expectedStatus
              AND e.retryCount = :expectedRetryCount
              AND e.processingStartedAt = :expectedProcessingStartedAt
            """)
    int cacheRecipientEmailIfClaimed(
            @Param("id") UUID id,
            @Param("expectedStatus") EmailDeliveryStatus expectedStatus,
            @Param("expectedRetryCount") int expectedRetryCount,
            @Param("expectedProcessingStartedAt") Instant expectedProcessingStartedAt,
            @Param("recipientEmail") String recipientEmail
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailDelivery e
            SET e.status = :sentStatus,
                e.sentAt = :sentAt,
                e.processingStartedAt = null,
                e.lastError = null
            WHERE e.id = :id
              AND e.status = :expectedStatus
              AND e.retryCount = :expectedRetryCount
              AND e.processingStartedAt = :expectedProcessingStartedAt
            """)
    int markSentIfClaimed(
            @Param("id") UUID id,
            @Param("expectedStatus") EmailDeliveryStatus expectedStatus,
            @Param("expectedRetryCount") int expectedRetryCount,
            @Param("expectedProcessingStartedAt") Instant expectedProcessingStartedAt,
            @Param("sentStatus") EmailDeliveryStatus sentStatus,
            @Param("sentAt") Instant sentAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailDelivery e
            SET e.status = :sentStatus,
                e.sentAt = :sentAt,
                e.processingStartedAt = null,
                e.lastError = null
            WHERE e.id = :id
              AND e.status = :expectedStatus
            """)
    int markSentIfStatus(
            @Param("id") UUID id,
            @Param("expectedStatus") EmailDeliveryStatus expectedStatus,
            @Param("sentStatus") EmailDeliveryStatus sentStatus,
            @Param("sentAt") Instant sentAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailDelivery e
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
            @Param("expectedStatus") EmailDeliveryStatus expectedStatus,
            @Param("expectedRetryCount") int expectedRetryCount,
            @Param("expectedProcessingStartedAt") Instant expectedProcessingStartedAt,
            @Param("nextStatus") EmailDeliveryStatus nextStatus,
            @Param("nextRetryCount") int nextRetryCount,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("lastError") String lastError
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailDelivery e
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
            @Param("expectedStatus") EmailDeliveryStatus expectedStatus,
            @Param("expectedRetryCount") int expectedRetryCount,
            @Param("nextStatus") EmailDeliveryStatus nextStatus,
            @Param("nextRetryCount") int nextRetryCount,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("lastError") String lastError
    );
}
