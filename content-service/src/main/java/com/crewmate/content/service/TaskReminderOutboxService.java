package com.crewmate.content.service;

import com.crewmate.content.dto.TaskReminderEvent;
import com.crewmate.content.entity.OutboxEvent;
import com.crewmate.content.entity.OutboxStatus;
import com.crewmate.content.entity.ProductionTask;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.repository.OutboxEventRepository;
import com.crewmate.content.repository.ProductionTaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Coordinates short database transactions for enqueuing task reminders and managing outbox state.
 * <p>
 * Retry semantics: {@code maxRetries} represents the maximum total delivery attempts
 * (including the initial attempt). {@code retryCount} starts at {@code 0} and increments after
 * each failed attempt or abandoned-processing recovery; once {@code retryCount >= maxRetries},
 * the record transitions to {@link OutboxStatus#FAILED}.
 */
@Service
public class TaskReminderOutboxService {

    private static final Logger log = LoggerFactory.getLogger(TaskReminderOutboxService.class);
    private static final int MAX_ERROR_LENGTH = 1000;
    private static final long MAX_BACKOFF_MS = 300_000L;

    private final ProductionTaskRepository productionTaskRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final Clock clock;
    private final JsonMapper jsonMapper;

    public TaskReminderOutboxService(
            ProductionTaskRepository productionTaskRepository,
            OutboxEventRepository outboxEventRepository,
            Clock clock
    ) {
        this.productionTaskRepository = productionTaskRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.clock = clock;
        this.jsonMapper = JacksonMapperUtils.enhancedJsonMapper();
    }

    /**
     * Atomically marks a due task reminder as enqueued and inserts its outbox event in one transaction.
     *
     * @return {@code true} if a new outbox event was persisted, {@code false} if skipped or already enqueued
     */
    @Transactional
    public boolean enqueueDueReminder(UUID taskId, Instant now) {
        Instant effectiveNow = now.truncatedTo(ChronoUnit.MILLIS);
        ProductionTask task = productionTaskRepository.findByIdForUpdate(taskId).orElse(null);
        if (task == null || !isReminderDue(task, now)) {
            return false;
        }

        String dedupeKey = buildDedupeKey(task.getId(), task.getReminderAt());
        if (outboxEventRepository.existsByDedupeKey(dedupeKey)) {
            task.setReminderEnqueuedAt(effectiveNow);
            productionTaskRepository.saveAndFlush(task);
            return false;
        }

        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                task.getId(),
                task.getUserId(),
                task.getTitle(),
                task.getDueAt(),
                task.getReminderAt()
        );
        String payload = serializeEvent(event);

        task.setReminderEnqueuedAt(effectiveNow);
        productionTaskRepository.saveAndFlush(task);

        OutboxEvent outboxEvent = new OutboxEvent();
        outboxEvent.setEventId(event.eventId());
        outboxEvent.setTaskId(task.getId());
        outboxEvent.setEventType(event.eventType());
        outboxEvent.setPayload(payload);
        outboxEvent.setDedupeKey(dedupeKey);
        outboxEvent.setStatus(OutboxStatus.PENDING);
        outboxEvent.setRetryCount(0);
        outboxEvent.setNextAttemptAt(effectiveNow);
        outboxEventRepository.saveAndFlush(outboxEvent);

        log.info("Enqueued outbox task reminder eventId={} taskId={}", event.eventId(), task.getId());
        return true;
    }

    /**
     * Recovers abandoned {@code PROCESSING} records older than {@code staleProcessingTimeout} and
     * atomically claims the next eligible batch of {@code PENDING} records using {@code SKIP LOCKED}.
     */
    @Transactional
    public List<OutboxEvent> claimPendingEvents(int batchSize, int maxRetries, Duration staleProcessingTimeout) {
        Instant now = currentMillis();
        Instant staleBefore = now.minus(staleProcessingTimeout);

        List<UUID> staleIds = outboxEventRepository.findStaleCandidateIds(
                OutboxStatus.PROCESSING,
                staleBefore,
                PageRequest.of(0, batchSize)
        );
        if (!staleIds.isEmpty()) {
            List<OutboxEvent> staleEvents = outboxEventRepository.findStaleProcessing(
                    staleIds,
                    OutboxStatus.PROCESSING,
                    staleBefore
            );
            for (OutboxEvent stale : staleEvents) {
                int nextRetry = stale.getRetryCount() + 1;
                stale.setRetryCount(nextRetry);
                stale.setProcessingStartedAt(null);
                stale.setLastError(buildStaleRecoveryError(stale.getLastError(), nextRetry >= maxRetries));
                if (nextRetry >= maxRetries) {
                    stale.setStatus(OutboxStatus.FAILED);
                } else {
                    stale.setStatus(OutboxStatus.PENDING);
                    stale.setNextAttemptAt(now);
                }
                log.warn("Recovered stale PROCESSING outbox eventId={} taskId={} status={} retryCount={}",
                        stale.getEventId(), stale.getTaskId(), stale.getStatus(), nextRetry);
            }
            if (!staleEvents.isEmpty()) {
                outboxEventRepository.saveAllAndFlush(staleEvents);
            }
        }

        List<UUID> candidateIds = outboxEventRepository.findDueCandidateIds(
                OutboxStatus.PENDING,
                now,
                maxRetries,
                PageRequest.of(0, batchSize)
        );
        if (candidateIds.isEmpty()) {
            return List.of();
        }

        List<OutboxEvent> dueEvents = outboxEventRepository.findDueForProcessing(
                candidateIds,
                OutboxStatus.PENDING,
                now,
                maxRetries
        );
        dueEvents.sort(Comparator.comparing(OutboxEvent::getNextAttemptAt).thenComparing(OutboxEvent::getCreatedAt));
        for (OutboxEvent event : dueEvents) {
            event.setStatus(OutboxStatus.PROCESSING);
            event.setProcessingStartedAt(now);
        }
        if (!dueEvents.isEmpty()) {
            outboxEventRepository.saveAllAndFlush(dueEvents);
        }
        return dueEvents;
    }

    /**
     * Conditionally marks an outbox event as {@link OutboxStatus#PUBLISHED} only if it is still
     * {@link OutboxStatus#PROCESSING}.
     *
     * @return {@code true} if the row transitioned to {@code PUBLISHED}, {@code false} otherwise
     */
    @Transactional
    public boolean markPublished(UUID outboxId) {
        int updated = outboxEventRepository.markPublishedIfStatus(
                outboxId,
                OutboxStatus.PROCESSING,
                OutboxStatus.PUBLISHED,
                currentMillis()
        );
        if (updated == 0) {
            log.debug("Skipped markPublished for outboxId={} because record is not in PROCESSING state", outboxId);
            return false;
        }
        return true;
    }

    /**
     * Conditionally marks a claimed outbox event as {@link OutboxStatus#PUBLISHED} only if it is
     * still in {@link OutboxStatus#PROCESSING} for the exact claim attempt.
     *
     * @return {@code true} if the row transitioned to {@code PUBLISHED}, {@code false} if superseded or not PROCESSING
     */
    @Transactional
    public boolean markPublished(UUID outboxId, int expectedRetryCount, Instant expectedProcessingStartedAt) {
        if (expectedProcessingStartedAt == null) {
            return markPublished(outboxId);
        }
        int updated = outboxEventRepository.markPublishedIfClaimed(
                outboxId,
                OutboxStatus.PROCESSING,
                expectedRetryCount,
                expectedProcessingStartedAt,
                OutboxStatus.PUBLISHED,
                currentMillis()
        );
        if (updated == 0) {
            log.warn("Skipped stale markPublished for outboxId={} expectedRetryCount={}",
                    outboxId, expectedRetryCount);
            return false;
        }
        return true;
    }

    /**
     * Conditionally records a publish failure only if the record is still {@link OutboxStatus#PROCESSING}.
     *
     * @return {@code true} if the state transition succeeded, {@code false} otherwise
     */
    @Transactional
    public boolean markPublishFailed(UUID outboxId, Throwable failure, int maxRetries, long baseBackoffMs) {
        OutboxEvent current = outboxEventRepository.findById(outboxId).orElse(null);
        if (current == null || current.getStatus() != OutboxStatus.PROCESSING) {
            log.debug("Skipped markPublishFailed for outboxId={} because record is not in PROCESSING state", outboxId);
            return false;
        }
        return applyConditionalFailureTransition(
                current.getId(),
                current.getEventId(),
                current.getTaskId(),
                current.getRetryCount(),
                null,
                failure,
                maxRetries,
                baseBackoffMs
        );
    }

    /**
     * Conditionally records a publish failure for a specific claim attempt only if the row is still
     * in {@link OutboxStatus#PROCESSING} for that claim.
     *
     * @return {@code true} if the state transition succeeded, {@code false} if superseded or not PROCESSING
     */
    @Transactional
    public boolean markPublishFailed(
            UUID outboxId,
            int expectedRetryCount,
            Instant expectedProcessingStartedAt,
            Throwable failure,
            int maxRetries,
            long baseBackoffMs
    ) {
        OutboxEvent current = outboxEventRepository.findById(outboxId).orElse(null);
        if (current == null || current.getStatus() != OutboxStatus.PROCESSING) {
            log.warn("Skipped stale markPublishFailed for outboxId={} expectedRetryCount={}",
                    outboxId, expectedRetryCount);
            return false;
        }
        return applyConditionalFailureTransition(
                outboxId,
                current.getEventId(),
                current.getTaskId(),
                expectedRetryCount,
                expectedProcessingStartedAt,
                failure,
                maxRetries,
                baseBackoffMs
        );
    }

    private boolean applyConditionalFailureTransition(
            UUID outboxId,
            UUID eventId,
            UUID taskId,
            int expectedRetryCount,
            Instant expectedProcessingStartedAt,
            Throwable failure,
            int maxRetries,
            long baseBackoffMs
    ) {
        Instant now = currentMillis();
        int nextRetryCount = expectedRetryCount + 1;
        String errorSummary = formatError(failure);
        boolean exhausted = nextRetryCount >= maxRetries;
        OutboxStatus nextStatus = exhausted ? OutboxStatus.FAILED : OutboxStatus.PENDING;
        Instant nextAttemptAt = exhausted
                ? now
                : now.plusMillis(computeBackoffMs(baseBackoffMs, nextRetryCount));

        int updated = expectedProcessingStartedAt != null
                ? outboxEventRepository.markFailedIfClaimed(
                outboxId,
                OutboxStatus.PROCESSING,
                expectedRetryCount,
                expectedProcessingStartedAt,
                nextStatus,
                nextRetryCount,
                nextAttemptAt,
                errorSummary
        )
                : outboxEventRepository.markFailedIfStatusAndRetryCount(
                outboxId,
                OutboxStatus.PROCESSING,
                expectedRetryCount,
                nextStatus,
                nextRetryCount,
                nextAttemptAt,
                errorSummary
        );

        if (updated == 0) {
            log.warn("Skipped stale markPublishFailed update for outboxId={} eventId={} expectedRetryCount={}",
                    outboxId, eventId, expectedRetryCount);
            return false;
        }

        if (exhausted) {
            log.error("Outbox event marked FAILED after {} attempts: eventId={} taskId={}",
                    nextRetryCount, eventId, taskId);
        } else {
            log.warn("Outbox event scheduled for retry attempt #{}: eventId={} taskId={} nextAttemptAt={}",
                    nextRetryCount, eventId, taskId, nextAttemptAt);
        }
        return true;
    }

    private Instant currentMillis() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private boolean isReminderDue(ProductionTask task, Instant now) {
        return task.getReminderAt() != null
                && !task.getReminderAt().isAfter(now)
                && task.getStatus() != TaskStatus.COMPLETED
                && task.getReminderEnqueuedAt() == null;
    }

    private String buildDedupeKey(UUID taskId, Instant reminderAt) {
        return "TASK_REMINDER_DUE:" + taskId + ":" + reminderAt;
    }

    private String serializeEvent(TaskReminderEvent event) {
        return jsonMapper.writeValueAsString(event);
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
        String combined = prefix + " (previous: " + previousError + ")";
        return truncateError(combined);
    }

    private String formatError(Throwable failure) {
        if (failure == null) {
            return "Unknown Kafka publish error";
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
