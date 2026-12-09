package com.crewmate.content.service;

import com.crewmate.content.common.exception.EventPublishException;
import com.crewmate.content.dto.TaskReminderEvent;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Publishes task reminder events to Apache Kafka using {@code taskId} as the partition key.
 */
@Service
public class TaskReminderProducer {

    private static final Logger log = LoggerFactory.getLogger(TaskReminderProducer.class);

    private final KafkaTemplate<String, TaskReminderEvent> kafkaTemplate;
    private final String taskRemindersTopic;

    public TaskReminderProducer(
            KafkaTemplate<String, TaskReminderEvent> kafkaTemplate,
            @Value("${crewmate.kafka.topics.task-reminders:task-reminders}") String taskRemindersTopic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.taskRemindersTopic = taskRemindersTopic;
    }

    /**
     * Publishes a task reminder event asynchronously and preserves broker failures on the returned future.
     */
    public CompletableFuture<SendResult<String, TaskReminderEvent>> sendTaskReminder(TaskReminderEvent event) {
        validateEvent(event);
        String key = event.taskId().toString();

        final CompletableFuture<SendResult<String, TaskReminderEvent>> future;
        try {
            future = kafkaTemplate.send(taskRemindersTopic, key, event);
            if (future == null) {
                throw new IllegalStateException("KafkaTemplate returned a null send future");
            }
        } catch (RuntimeException ex) {
            log.error("Failed to submit task reminder eventId={} taskId={} to topic={}: {}",
                    event.eventId(), event.taskId(), taskRemindersTopic, ex.getMessage(), ex);
            throw new EventPublishException("Failed to publish task reminder event: " + event.eventId(), ex);
        }

        // Attach logging side-effect without altering exception propagation on the returned future.
        future.whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("Async Kafka publish failed for eventId={} taskId={} topic={}: {}",
                        event.eventId(), event.taskId(), taskRemindersTopic, ex.getMessage(), ex);
                return;
            }
            if (result != null && result.getRecordMetadata() != null) {
                RecordMetadata metadata = result.getRecordMetadata();
                log.info("Published task reminder eventId={} taskId={} topic={} partition={} offset={}",
                        event.eventId(), event.taskId(), metadata.topic(), metadata.partition(), metadata.offset());
            }
        });

        return future;
    }

    private void validateEvent(TaskReminderEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("TaskReminderEvent must not be null");
        }
        if (event.eventId() == null) {
            throw new IllegalArgumentException("TaskReminderEvent eventId is required");
        }
        if (event.taskId() == null) {
            throw new IllegalArgumentException("TaskReminderEvent taskId is required");
        }
        if (event.userId() == null) {
            throw new IllegalArgumentException("TaskReminderEvent userId is required");
        }
        if (event.taskTitle() == null || event.taskTitle().isBlank()) {
            throw new IllegalArgumentException("TaskReminderEvent taskTitle must not be blank");
        }
        if (event.occurredAt() == null) {
            throw new IllegalArgumentException("TaskReminderEvent occurredAt is required");
        }
        if (event.eventType() == null || event.eventType().isBlank()) {
            throw new IllegalArgumentException("TaskReminderEvent eventType must not be blank");
        }
        if (event.eventVersion() == null || event.eventVersion() < 1) {
            throw new IllegalArgumentException("TaskReminderEvent eventVersion must be positive");
        }
    }
}
