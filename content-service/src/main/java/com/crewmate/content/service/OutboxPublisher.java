package com.crewmate.content.service;

import com.crewmate.content.dto.TaskReminderEvent;
import com.crewmate.content.entity.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Polls pending outbox records and publishes them to Kafka outside open database transactions.
 * <p>
 * Timing invariant & sensible defaults:
 * {@code staleProcessingMs} should exceed {@code batchSize * sendTimeoutMs} with safety margin
 * so an active publisher experiencing slow Kafka timeouts does not have its claimed batch
 * reclaimed as abandoned. Recommended defaults: {@code batchSize=10..20},
 * {@code sendTimeoutMs=5000}, {@code pollIntervalMs=5000} (fixed delay),
 * {@code staleProcessingMs=120000}, {@code maxRetries=5} (total attempts including initial attempt),
 * {@code retryBackoffMs=5000} (exponential backoff capped at 5 minutes).
 */
@Service
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final TaskReminderOutboxService outboxService;
    private final TaskReminderProducer taskReminderProducer;
    private final JsonMapper jsonMapper;
    private final int batchSize;
    private final int maxRetries;
    private final long retryBackoffMs;
    private final long sendTimeoutMs;
    private final long staleProcessingMs;

    public OutboxPublisher(
            TaskReminderOutboxService outboxService,
            TaskReminderProducer taskReminderProducer,
            @Value("${crewmate.outbox.batch-size:50}") int batchSize,
            @Value("${crewmate.outbox.max-retries:5}") int maxRetries,
            @Value("${crewmate.outbox.retry-backoff-ms:5000}") long retryBackoffMs,
            @Value("${crewmate.outbox.send-timeout-ms:5000}") long sendTimeoutMs,
            @Value("${crewmate.outbox.stale-processing-ms:60000}") long staleProcessingMs
    ) {
        this.outboxService = outboxService;
        this.taskReminderProducer = taskReminderProducer;
        this.jsonMapper = JacksonMapperUtils.enhancedJsonMapper();
        this.batchSize = Math.max(batchSize, 1);
        this.maxRetries = Math.max(maxRetries, 1);
        this.retryBackoffMs = Math.max(retryBackoffMs, 100L);
        this.sendTimeoutMs = Math.max(sendTimeoutMs, 100L);
        this.staleProcessingMs = Math.max(staleProcessingMs, 1000L);

        long maxBatchDurationMs = (long) this.batchSize * this.sendTimeoutMs;
        if (this.staleProcessingMs <= maxBatchDurationMs) {
            log.warn("Configured staleProcessingMs={}ms is not greater than max batch duration (batchSize={} * sendTimeoutMs={} = {}ms); "
                            + "consider increasing staleProcessingMs or lowering batchSize to avoid premature stale recovery",
                    this.staleProcessingMs, this.batchSize, this.sendTimeoutMs, maxBatchDurationMs);
        }
    }

    @Scheduled(fixedDelayString = "${crewmate.outbox.poll-interval-ms:5000}")
    public void pollOutbox() {
        publishPendingEvents();
    }

    /**
     * Claims a batch of pending outbox events, publishes each to Kafka without holding a DB lock,
     * and applies claim-verified status updates strictly after Kafka acknowledgement or failure.
     *
     * @return number of events acknowledged and marked {@code PUBLISHED}
     */
    public int publishPendingEvents() {
        List<OutboxEvent> claimed = outboxService.claimPendingEvents(
                batchSize,
                maxRetries,
                Duration.ofMillis(staleProcessingMs)
        );
        if (claimed.isEmpty()) {
            return 0;
        }

        int publishedCount = 0;
        for (OutboxEvent record : claimed) {
            try {
                TaskReminderEvent event = jsonMapper.readValue(record.getPayload(), TaskReminderEvent.class);
                taskReminderProducer.sendTaskReminder(event)
                        .get(sendTimeoutMs, TimeUnit.MILLISECONDS);
                if (outboxService.markPublished(
                        record.getId(),
                        record.getRetryCount(),
                        record.getProcessingStartedAt()
                )) {
                    publishedCount++;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                outboxService.markPublishFailed(
                        record.getId(),
                        record.getRetryCount(),
                        record.getProcessingStartedAt(),
                        ex,
                        maxRetries,
                        retryBackoffMs
                );
                log.warn("Interrupted while publishing outbox eventId={} taskId={}",
                        record.getEventId(), record.getTaskId());
                break;
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                log.error("Kafka publish failed for outbox eventId={} taskId={}: {}",
                        record.getEventId(), record.getTaskId(), cause.getMessage());
                outboxService.markPublishFailed(
                        record.getId(),
                        record.getRetryCount(),
                        record.getProcessingStartedAt(),
                        cause,
                        maxRetries,
                        retryBackoffMs
                );
            } catch (Exception ex) {
                log.error("Failed publishing outbox eventId={} taskId={}: {}",
                        record.getEventId(), record.getTaskId(), ex.getMessage());
                outboxService.markPublishFailed(
                        record.getId(),
                        record.getRetryCount(),
                        record.getProcessingStartedAt(),
                        ex,
                        maxRetries,
                        retryBackoffMs
                );
            }
        }
        return publishedCount;
    }
}
