package com.crewmate.notification.service;

import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
import com.crewmate.notification.repository.EmailDeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Coordinates short database transactions for claiming, caching recipients, recovering,
 * and updating {@link EmailDelivery} outbox state.
 * <p>
 * Retry semantics: {@code maxRetries} represents the maximum total delivery attempts
 * (including the initial attempt). {@code retryCount} starts at {@code 0} and increments after
 * each failed attempt or abandoned-processing recovery; once {@code retryCount >= maxRetries},
 * the record transitions to {@link EmailDeliveryStatus#FAILED}.
 */
@Service
public class EmailOutboxService {

    private static final Logger log = LoggerFactory.getLogger(EmailOutboxService.class);
    private static final int MAX_ERROR_LENGTH = 1000;
    private static final long MAX_BACKOFF_MS = 300_000L;

    private final EmailDeliveryRepository emailDeliveryRepository;
    private final Clock clock;
    private final Duration maxAge;

    public EmailOutboxService(
            EmailDeliveryRepository emailDeliveryRepository,
            Clock clock,
            @Value("${crewmate.email.outbox.max-age:24h}") Duration maxAge
    ) {
        if (maxAge.isZero() || maxAge.isNegative()) {
            throw new IllegalArgumentException("crewmate.email.outbox.max-age must be positive");
        }
        this.emailDeliveryRepository = emailDeliveryRepository;
        this.clock = clock;
        this.maxAge = maxAge;
    }

    /**
     * Recovers abandoned {@code PROCESSING} records older than {@code staleProcessingTimeout}
     * and atomically claims the next eligible batch of {@code PENDING} records using {@code SKIP LOCKED}.
     * Records older than the configured maximum age are failed first: reminders keep accumulating while
     * email is disabled, and enabling it must not send creators a burst of outdated messages.
     */
    @Transactional
    public List<EmailDelivery> claimPendingDeliveries(int batchSize, int maxRetries, Duration staleProcessingTimeout) {
        Instant now = currentMillis();
        Instant staleBefore = now.minus(staleProcessingTimeout);

        expireOutdatedDeliveries(now);

        List<UUID> staleIds = emailDeliveryRepository.findStaleCandidateIds(
                EmailDeliveryStatus.PROCESSING,
                staleBefore,
                PageRequest.of(0, batchSize)
        );
        if (!staleIds.isEmpty()) {
            List<EmailDelivery> staleDeliveries = emailDeliveryRepository.findStaleProcessing(
                    staleIds,
                    EmailDeliveryStatus.PROCESSING,
                    staleBefore
            );
            for (EmailDelivery stale : staleDeliveries) {
                int nextRetry = stale.getRetryCount() + 1;
                stale.setRetryCount(nextRetry);
                stale.setProcessingStartedAt(null);
                stale.setLastError(buildStaleRecoveryError(stale.getLastError(), nextRetry >= maxRetries));
                if (nextRetry >= maxRetries) {
                    stale.setStatus(EmailDeliveryStatus.FAILED);
                } else {
                    stale.setStatus(EmailDeliveryStatus.PENDING);
                    stale.setNextAttemptAt(now);
                }
                log.warn("Recovered stale PROCESSING email delivery eventId={} taskId={} status={} retryCount={}",
                        stale.getEventId(), stale.getTaskId(), stale.getStatus(), nextRetry);
            }
            if (!staleDeliveries.isEmpty()) {
                emailDeliveryRepository.saveAllAndFlush(staleDeliveries);
            }
        }

        List<UUID> candidateIds = emailDeliveryRepository.findDueCandidateIds(
                EmailDeliveryStatus.PENDING,
                now,
                maxRetries,
                PageRequest.of(0, batchSize)
        );
        if (candidateIds.isEmpty()) {
            return List.of();
        }

        List<EmailDelivery> dueDeliveries = emailDeliveryRepository.findDueForProcessing(
                candidateIds,
                EmailDeliveryStatus.PENDING,
                now,
                maxRetries
        );
        dueDeliveries.sort(Comparator.comparing(EmailDelivery::getNextAttemptAt).thenComparing(EmailDelivery::getCreatedAt));
        for (EmailDelivery delivery : dueDeliveries) {
            delivery.setStatus(EmailDeliveryStatus.PROCESSING);
            delivery.setProcessingStartedAt(now);
        }
        if (!dueDeliveries.isEmpty()) {
            emailDeliveryRepository.saveAllAndFlush(dueDeliveries);
        }
        return dueDeliveries;
    }

    /**
     * Caches a validated recipient email on an actively claimed {@code PROCESSING} delivery record.
     */
    @Transactional
    public boolean cacheRecipientEmail(
            UUID deliveryId,
            int expectedRetryCount,
            Instant expectedProcessingStartedAt,
            String recipientEmail
    ) {
        if (expectedProcessingStartedAt == null) {
            return false;
        }
        int updated = emailDeliveryRepository.cacheRecipientEmailIfClaimed(
                deliveryId,
                EmailDeliveryStatus.PROCESSING,
                expectedRetryCount,
                expectedProcessingStartedAt,
                recipientEmail
        );
        return updated > 0;
    }

    @Transactional
    public boolean markSent(UUID deliveryId) {
        int updated = emailDeliveryRepository.markSentIfStatus(
                deliveryId,
                EmailDeliveryStatus.PROCESSING,
                EmailDeliveryStatus.SENT,
                currentMillis()
        );
        if (updated == 0) {
            log.debug("Skipped markSent for deliveryId={} because record is not in PROCESSING state", deliveryId);
            return false;
        }
        return true;
    }

    @Transactional
    public boolean markSent(UUID deliveryId, int expectedRetryCount, Instant expectedProcessingStartedAt) {
        if (expectedProcessingStartedAt == null) {
            return markSent(deliveryId);
        }
        int updated = emailDeliveryRepository.markSentIfClaimed(
                deliveryId,
                EmailDeliveryStatus.PROCESSING,
                expectedRetryCount,
                expectedProcessingStartedAt,
                EmailDeliveryStatus.SENT,
                currentMillis()
        );
        if (updated == 0) {
            log.warn("Skipped stale markSent for deliveryId={} expectedRetryCount={}", deliveryId, expectedRetryCount);
            return false;
        }
        return true;
    }

    @Transactional
    public boolean markTransientFailure(UUID deliveryId, Throwable failure, int maxRetries, long baseBackoffMs) {
        EmailDelivery current = emailDeliveryRepository.findById(deliveryId).orElse(null);
        if (current == null || current.getStatus() != EmailDeliveryStatus.PROCESSING) {
            return false;
        }
        return applyConditionalFailureTransition(
                current.getId(),
                current.getEventId(),
                current.getTaskId(),
                current.getRetryCount(),
                null,
                failure,
                false,
                maxRetries,
                baseBackoffMs
        );
    }

    @Transactional
    public boolean markTransientFailure(
            UUID deliveryId,
            int expectedRetryCount,
            Instant expectedProcessingStartedAt,
            Throwable failure,
            int maxRetries,
            long baseBackoffMs
    ) {
        EmailDelivery current = emailDeliveryRepository.findById(deliveryId).orElse(null);
        if (current == null || current.getStatus() != EmailDeliveryStatus.PROCESSING) {
            log.warn("Skipped stale markTransientFailure for deliveryId={} expectedRetryCount={}",
                    deliveryId, expectedRetryCount);
            return false;
        }
        return applyConditionalFailureTransition(
                deliveryId,
                current.getEventId(),
                current.getTaskId(),
                expectedRetryCount,
                expectedProcessingStartedAt,
                failure,
                false,
                maxRetries,
                baseBackoffMs
        );
    }

    @Transactional
    public boolean markPermanentlyFailed(UUID deliveryId, Throwable failure) {
        EmailDelivery current = emailDeliveryRepository.findById(deliveryId).orElse(null);
        if (current == null || current.getStatus() != EmailDeliveryStatus.PROCESSING) {
            return false;
        }
        return applyConditionalFailureTransition(
                current.getId(),
                current.getEventId(),
                current.getTaskId(),
                current.getRetryCount(),
                null,
                failure,
                true,
                1,
                0L
        );
    }

    @Transactional
    public boolean markPermanentlyFailed(
            UUID deliveryId,
            int expectedRetryCount,
            Instant expectedProcessingStartedAt,
            Throwable failure
    ) {
        EmailDelivery current = emailDeliveryRepository.findById(deliveryId).orElse(null);
        if (current == null || current.getStatus() != EmailDeliveryStatus.PROCESSING) {
            log.warn("Skipped stale markPermanentlyFailed for deliveryId={} expectedRetryCount={}",
                    deliveryId, expectedRetryCount);
            return false;
        }
        return applyConditionalFailureTransition(
                deliveryId,
                current.getEventId(),
                current.getTaskId(),
                expectedRetryCount,
                expectedProcessingStartedAt,
                failure,
                true,
                1,
                0L
        );
    }

    private boolean applyConditionalFailureTransition(
            UUID deliveryId,
            UUID eventId,
            UUID taskId,
            int expectedRetryCount,
            Instant expectedProcessingStartedAt,
            Throwable failure,
            boolean forcePermanentFailure,
            int maxRetries,
            long baseBackoffMs
    ) {
        Instant now = currentMillis();
        int nextRetryCount = expectedRetryCount + 1;
        String errorSummary = formatError(failure);
        boolean exhausted = forcePermanentFailure || nextRetryCount >= maxRetries;
        EmailDeliveryStatus nextStatus = exhausted ? EmailDeliveryStatus.FAILED : EmailDeliveryStatus.PENDING;
        Instant nextAttemptAt = exhausted
                ? now
                : now.plusMillis(computeBackoffMs(baseBackoffMs, nextRetryCount));

        int updated = expectedProcessingStartedAt != null
                ? emailDeliveryRepository.markFailedIfClaimed(
                deliveryId,
                EmailDeliveryStatus.PROCESSING,
                expectedRetryCount,
                expectedProcessingStartedAt,
                nextStatus,
                nextRetryCount,
                nextAttemptAt,
                errorSummary
        )
                : emailDeliveryRepository.markFailedIfStatusAndRetryCount(
                deliveryId,
                EmailDeliveryStatus.PROCESSING,
                expectedRetryCount,
                nextStatus,
                nextRetryCount,
                nextAttemptAt,
                errorSummary
        );

        if (updated == 0) {
            log.warn("Skipped stale failure transition for deliveryId={} eventId={} expectedRetryCount={}",
                    deliveryId, eventId, expectedRetryCount);
            return false;
        }

        if (exhausted) {
            log.error("Email delivery marked FAILED after {} attempt(s): eventId={} taskId={}",
                    nextRetryCount, eventId, taskId);
        } else {
            log.warn("Email delivery scheduled for retry attempt #{}: eventId={} taskId={} nextAttemptAt={}",
                    nextRetryCount, eventId, taskId, nextAttemptAt);
        }
        return true;
    }

    private void expireOutdatedDeliveries(Instant now) {
        int expired = emailDeliveryRepository.expirePendingCreatedBefore(
                EmailDeliveryStatus.PENDING,
                now.minus(maxAge),
                EmailDeliveryStatus.FAILED,
                "Expired: not delivered within " + maxAge
        );
        if (expired > 0) {
            log.warn("Expired {} undelivered reminder email(s) older than {}", expired, maxAge);
        }
    }

    private Instant currentMillis() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private long computeBackoffMs(long baseBackoffMs, int failedAttempts) {
        long safeBase = Math.max(baseBackoffMs, 100L);
        int shift = Math.min(Math.max(failedAttempts - 1, 0), 10);
        long delay = safeBase * (1L << shift);
        return Math.min(delay, MAX_BACKOFF_MS);
    }

    private String buildStaleRecoveryError(String previousError, boolean exhausted) {
        String prefix = exhausted
                ? "Recovered abandoned PROCESSING attempt and exceeded maxRetries"
                : "Recovered abandoned PROCESSING attempt for retry";
        if (previousError == null || previousError.isBlank()) {
            return prefix;
        }
        return truncateError(prefix + " (previous: " + previousError + ")");
    }

    private String formatError(Throwable failure) {
        if (failure == null) {
            return "Unknown email delivery error";
        }
        String message = failure.getMessage();
        String summary = (message != null && !message.isBlank())
                ? failure.getClass().getSimpleName() + ": " + message
                : failure.getClass().getSimpleName();
        return truncateError(summary);
    }

    private String truncateError(String value) {
        return value.length() <= MAX_ERROR_LENGTH
                ? value
                : value.substring(0, MAX_ERROR_LENGTH);
    }
}
