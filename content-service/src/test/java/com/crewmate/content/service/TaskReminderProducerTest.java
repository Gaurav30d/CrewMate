package com.crewmate.content.service;

import com.crewmate.content.common.exception.EventPublishException;
import com.crewmate.content.dto.TaskReminderEvent;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.support.SendResult;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskReminderProducerTest {

    private static final String TOPIC = "task-reminders";

    @Mock
    private KafkaTemplate<String, TaskReminderEvent> kafkaTemplate;

    private TaskReminderProducer producer;

    @BeforeEach
    void setUp() {
        producer = new TaskReminderProducer(kafkaTemplate, TOPIC);
    }

    @Test
    void sendTaskReminderUsesTaskIdAsKeyAndReturnsFuture() {
        UUID taskId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                taskId,
                userId,
                "Record YouTube Short",
                Instant.parse("2026-12-08T18:00:00Z"),
                Instant.parse("2026-12-08T17:00:00Z")
        );

        ProducerRecord<String, TaskReminderEvent> record = new ProducerRecord<>(TOPIC, taskId.toString(), event);
        RecordMetadata metadata = new RecordMetadata(new TopicPartition(TOPIC, 0), 0L, 12, 0L, 0, 0);
        SendResult<String, TaskReminderEvent> sendResult = new SendResult<>(record, metadata);

        when(kafkaTemplate.send(TOPIC, taskId.toString(), event))
                .thenReturn(CompletableFuture.completedFuture(sendResult));

        CompletableFuture<SendResult<String, TaskReminderEvent>> future = producer.sendTaskReminder(event);

        assertThat(future.join().getRecordMetadata().offset()).isEqualTo(12L);
        verify(kafkaTemplate).send(TOPIC, taskId.toString(), event);
    }

    @Test
    void jacksonJsonSerializerSerializesVersionedContractWithoutTypeHeaders() throws Exception {
        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Publish Reel",
                Instant.parse("2026-12-09T10:00:00Z"),
                Instant.parse("2026-12-09T09:00:00Z")
        );

        try (JacksonJsonSerializer<TaskReminderEvent> serializer =
                     new JacksonJsonSerializer<TaskReminderEvent>(JacksonMapperUtils.enhancedJsonMapper()).noTypeInfo()) {
            RecordHeaders headers = new RecordHeaders();
            byte[] payload = serializer.serialize(TOPIC, headers, event);

            assertThat(headers.lastHeader("__TypeId__")).isNull();

            ObjectMapper mapper = JacksonMapperUtils.enhancedJsonMapper();
            JsonNode json = mapper.readTree(new String(payload, StandardCharsets.UTF_8));
            assertThat(json.get("eventId").asString()).isEqualTo(event.eventId().toString());
            assertThat(json.get("taskId").asString()).isEqualTo(event.taskId().toString());
            assertThat(json.get("userId").asString()).isEqualTo(event.userId().toString());
            assertThat(json.get("taskTitle").asString()).isEqualTo("Publish Reel");
            assertThat(json.get("eventType").asString()).isEqualTo("TaskReminderDue");
            assertThat(json.get("eventVersion").asInt()).isEqualTo(1);
        }
    }

    @Test
    void sendTaskReminderPropagatesAsyncFailure() {
        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Edit Hook",
                Instant.now().plusSeconds(3600),
                Instant.now()
        );

        CompletableFuture<SendResult<String, TaskReminderEvent>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new TimeoutException("Broker unavailable"));

        when(kafkaTemplate.send(TOPIC, event.taskId().toString(), event)).thenReturn(failedFuture);

        CompletableFuture<SendResult<String, TaskReminderEvent>> result = producer.sendTaskReminder(event);

        assertThatThrownBy(result::join)
                .isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(TimeoutException.class);
    }

    @Test
    void sendTaskReminderThrowsEventPublishExceptionOnSynchronousKafkaFailure() {
        TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Edit Hook",
                Instant.now().plusSeconds(3600),
                Instant.now()
        );

        when(kafkaTemplate.send(TOPIC, event.taskId().toString(), event))
                .thenThrow(new KafkaException("Kafka cluster down"));

        assertThatThrownBy(() -> producer.sendTaskReminder(event))
                .isInstanceOf(EventPublishException.class)
                .hasCauseInstanceOf(KafkaException.class);
    }

    @Test
    void sendTaskReminderRejectsInvalidEventsBeforeCallingKafka() {
        TaskReminderEvent blankTitle = new TaskReminderEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "   ",
                Instant.now(),
                Instant.now(),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.CURRENT_EVENT_VERSION
        );

        assertThatThrownBy(() -> producer.sendTaskReminder(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> producer.sendTaskReminder(blankTitle))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(kafkaTemplate);
    }
}
