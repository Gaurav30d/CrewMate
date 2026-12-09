package com.crewmate.content.service;

import com.crewmate.content.dto.TaskReminderEvent;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.support.SendResult;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EmbeddedKafka(topics = "task-reminders", partitions = 1)
@ActiveProfiles("test")
class TaskReminderProducerIntegrationTest {

    @Autowired
    private TaskReminderProducer taskReminderProducer;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Test
    void publishesSerializedTaskReminderEventToEmbeddedBroker() throws Exception {
        Map<String, Object> consumerProps = KafkaTestUtils.consumerProps(
                embeddedKafkaBroker, "content-producer-test-group", true
        );
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                consumerProps, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            embeddedKafkaBroker.consumeFromAnEmbeddedTopic(consumer, "task-reminders");

            UUID taskId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            Instant dueAt = Instant.parse("2026-12-10T15:30:00Z");
            Instant reminderAt = Instant.parse("2026-12-10T14:30:00Z");

            TaskReminderEvent event = TaskReminderEvent.taskReminderDue(
                    taskId, userId, "Finalize Shorts Script", dueAt, reminderAt
            );

            SendResult<String, TaskReminderEvent> sendResult = taskReminderProducer.sendTaskReminder(event).get();
            assertThat(sendResult.getRecordMetadata().topic()).isEqualTo("task-reminders");

            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(
                    consumer, "task-reminders", Duration.ofSeconds(10)
            );
            assertThat(record.key()).isEqualTo(taskId.toString());
            assertThat(record.headers().lastHeader("__TypeId__")).isNull();

            ObjectMapper mapper = JacksonMapperUtils.enhancedJsonMapper();
            JsonNode payload = mapper.readTree(record.value());
            assertThat(payload.get("eventId").asString()).isEqualTo(event.eventId().toString());
            assertThat(payload.get("taskId").asString()).isEqualTo(taskId.toString());
            assertThat(payload.get("userId").asString()).isEqualTo(userId.toString());
            assertThat(payload.get("taskTitle").asString()).isEqualTo("Finalize Shorts Script");
            assertThat(payload.get("eventType").asString()).isEqualTo("TaskReminderDue");
            assertThat(payload.get("eventVersion").asInt()).isEqualTo(1);
        }
    }
}
