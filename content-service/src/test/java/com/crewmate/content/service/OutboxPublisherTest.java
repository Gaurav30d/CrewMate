package com.crewmate.content.service;

import com.crewmate.content.dto.TaskReminderEvent;
import com.crewmate.content.entity.OutboxEvent;
import com.crewmate.content.entity.OutboxStatus;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private TaskReminderOutboxService outboxService;

    @Mock
    private TaskReminderProducer taskReminderProducer;

    private final JsonMapper jsonMapper = JacksonMapperUtils.enhancedJsonMapper();
    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new OutboxPublisher(
                outboxService,
                taskReminderProducer,
                10,
                3,
                100L,
                1000L,
                5000L
        );
    }

    @Test
    void publishPendingEventsMarksPublishedOnlyAfterKafkaAck() throws Exception {
        UUID outboxId = UUID.randomUUID();
        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Publish Video",
                Instant.parse("2026-12-10T18:00:00Z"),
                Instant.parse("2026-12-10T17:00:00Z")
        );
        OutboxEvent outboxRecord = buildOutboxRecord(outboxId, event);

        SendResult<String, TaskReminderEvent> sendResult = new SendResult<>(
                new ProducerRecord<>("task-reminders", event.taskId().toString(), event),
                new RecordMetadata(new TopicPartition("task-reminders", 0), 0L, 1, 0L, 0, 0)
        );

        Instant claimedAt = outboxRecord.getProcessingStartedAt();

        when(outboxService.claimPendingEvents(10, 3, Duration.ofMillis(5000)))
                .thenReturn(List.of(outboxRecord));
        when(taskReminderProducer.sendTaskReminder(any(TaskReminderEvent.class)))
                .thenReturn(CompletableFuture.completedFuture(sendResult));
        when(outboxService.markPublished(outboxId, 0, claimedAt)).thenReturn(true);

        int published = publisher.publishPendingEvents();

        assertThat(published).isEqualTo(1);
        ArgumentCaptor<TaskReminderEvent> eventCaptor = ArgumentCaptor.forClass(TaskReminderEvent.class);
        verify(taskReminderProducer).sendTaskReminder(eventCaptor.capture());
        assertThat(eventCaptor.getValue().eventId()).isEqualTo(event.eventId());
        verify(outboxService).markPublished(outboxId, 0, claimedAt);
        verify(outboxService, never()).markPublishFailed(any(), eq(0), any(), any(), eq(3), eq(100L));
    }

    @Test
    void publishPendingEventsRecordsRetryFailureAndNeverMarksPublishedWhenKafkaFails() {
        UUID outboxId = UUID.randomUUID();
        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Record Audio",
                Instant.parse("2026-12-10T18:00:00Z"),
                Instant.parse("2026-12-10T17:00:00Z")
        );
        OutboxEvent outboxRecord = buildOutboxRecord(outboxId, event);
        Instant claimedAt = outboxRecord.getProcessingStartedAt();

        CompletableFuture<SendResult<String, TaskReminderEvent>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new TimeoutException("Kafka broker unreachable"));

        when(outboxService.claimPendingEvents(10, 3, Duration.ofMillis(5000)))
                .thenReturn(List.of(outboxRecord));
        when(taskReminderProducer.sendTaskReminder(any(TaskReminderEvent.class)))
                .thenReturn(failedFuture);

        int published = publisher.publishPendingEvents();

        assertThat(published).isZero();
        verify(outboxService, never()).markPublished(any());
        verify(outboxService, never()).markPublished(any(), eq(0), any());
        verify(outboxService).markPublishFailed(
                eq(outboxId),
                eq(0),
                eq(claimedAt),
                any(TimeoutException.class),
                eq(3),
                eq(100L)
        );
    }

    @Test
    void publishPendingEventsDoesNotCountStaleClaimWhenMarkPublishedReturnsFalse() {
        UUID outboxId = UUID.randomUUID();
        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Stale Claim Video",
                Instant.parse("2026-12-10T18:00:00Z"),
                Instant.parse("2026-12-10T17:00:00Z")
        );
        OutboxEvent outboxRecord = buildOutboxRecord(outboxId, event);
        Instant claimedAt = outboxRecord.getProcessingStartedAt();

        SendResult<String, TaskReminderEvent> sendResult = new SendResult<>(
                new ProducerRecord<>("task-reminders", event.taskId().toString(), event),
                new RecordMetadata(new TopicPartition("task-reminders", 0), 0L, 1, 0L, 0, 0)
        );

        when(outboxService.claimPendingEvents(10, 3, Duration.ofMillis(5000)))
                .thenReturn(List.of(outboxRecord));
        when(taskReminderProducer.sendTaskReminder(any(TaskReminderEvent.class)))
                .thenReturn(CompletableFuture.completedFuture(sendResult));
        when(outboxService.markPublished(outboxId, 0, claimedAt)).thenReturn(false);

        int published = publisher.publishPendingEvents();

        assertThat(published).isZero();
    }

    private OutboxEvent buildOutboxRecord(UUID id, TaskReminderEvent event) {
        OutboxEvent record = new OutboxEvent();
        record.setId(id);
        record.setEventId(event.eventId());
        record.setTaskId(event.taskId());
        record.setEventType(event.eventType());
        record.setPayload(jsonMapper.writeValueAsString(event));
        record.setDedupeKey("TASK_REMINDER_DUE:" + event.taskId() + ":" + event.reminderAt());
        record.setStatus(OutboxStatus.PROCESSING);
        record.setRetryCount(0);
        record.setProcessingStartedAt(Instant.parse("2026-12-10T17:00:05Z"));
        return record;
    }
}
