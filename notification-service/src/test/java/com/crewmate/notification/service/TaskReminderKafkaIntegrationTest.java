package com.crewmate.notification.service;

import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
import com.crewmate.notification.entity.Notification;
import com.crewmate.notification.entity.NotificationType;
import com.crewmate.notification.repository.EmailDeliveryRepository;
import com.crewmate.notification.repository.NotificationRepository;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=true")
@EmbeddedKafka(topics = {"task-reminders", "task-reminders-dlt"}, partitions = 1)
@ActiveProfiles("test")
class TaskReminderKafkaIntegrationTest {

    private static final String TOPIC = "task-reminders";
    private static final String DLT_TOPIC = "task-reminders-dlt";

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private EmailDeliveryRepository emailDeliveryRepository;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private KafkaListenerEndpointRegistry listenerRegistry;

    private final ObjectMapper objectMapper = JacksonMapperUtils.enhancedJsonMapper();

    @BeforeEach
    void setUp() {
        emailDeliveryRepository.deleteAll();
        notificationRepository.deleteAll();
        for (MessageListenerContainer container : listenerRegistry.getListenerContainers()) {
            ContainerTestUtils.waitForAssignment(container, 1);
        }
    }

    @Test
    void validEventCreatesNotificationAndDuplicateEventIsIgnoredIdempotently() throws Exception {
        UUID firstEventId = UUID.randomUUID();
        UUID secondEventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();

        TaskReminderEvent firstEvent = new TaskReminderEvent(
                firstEventId,
                taskId,
                userId,
                "Record Tutorial Video",
                Instant.parse("2026-12-11T16:00:00Z"),
                Instant.parse("2026-12-11T15:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
        TaskReminderEvent secondDistinctEvent = new TaskReminderEvent(
                secondEventId,
                UUID.randomUUID(),
                userId,
                "Review Analytics",
                Instant.parse("2026-12-11T18:00:00Z"),
                Instant.parse("2026-12-11T17:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );

        String firstPayload = objectMapper.writeValueAsString(firstEvent);
        String secondPayload = objectMapper.writeValueAsString(secondDistinctEvent);

        try (Producer<String, String> producer = createStringProducer()) {
            // Deliver the same event twice, followed by a second distinct event as a fence.
            producer.send(new ProducerRecord<>(TOPIC, taskId.toString(), firstPayload)).get();
            producer.send(new ProducerRecord<>(TOPIC, taskId.toString(), firstPayload)).get();
            producer.send(new ProducerRecord<>(TOPIC, secondDistinctEvent.taskId().toString(), secondPayload)).get();
        }

        awaitCondition(
                () -> notificationRepository.existsByEventId(secondEventId)
                        && emailDeliveryRepository.existsByEventId(secondEventId),
                Duration.ofSeconds(10),
                "Expected consumer to process second task reminder event across both channels"
        );

        List<Notification> saved = notificationRepository.findAll();
        assertThat(saved).hasSize(2);

        List<EmailDelivery> savedEmails = emailDeliveryRepository.findAll();
        assertThat(savedEmails).hasSize(2);

        Notification firstSaved = saved.stream()
                .filter(n -> firstEventId.equals(n.getEventId()))
                .findFirst()
                .orElseThrow();
        assertThat(firstSaved.getUserId()).isEqualTo(userId);
        assertThat(firstSaved.getReferenceId()).isEqualTo(taskId);
        assertThat(firstSaved.getType()).isEqualTo(NotificationType.TASK_REMINDER);
        assertThat(firstSaved.getTitle()).isEqualTo("Task Reminder: Record Tutorial Video");
        assertThat(firstSaved.getMessage())
                .contains("Record Tutorial Video")
                .contains("December 11, 2026 at 9:30 PM IST");
        assertThat(firstSaved.isRead()).isFalse();

        EmailDelivery firstEmail = emailDeliveryRepository.findByEventId(firstEventId).orElseThrow();
        assertThat(firstEmail.getNotificationId()).isEqualTo(firstSaved.getId());
        assertThat(firstEmail.getUserId()).isEqualTo(userId);
        assertThat(firstEmail.getTaskId()).isEqualTo(taskId);
        assertThat(firstEmail.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);
        assertThat(firstEmail.getRetryCount()).isZero();
        assertThat(firstEmail.getSubject()).isEqualTo("Task Reminder: Record Tutorial Video");
        assertThat(firstEmail.getBody())
                .contains("Record Tutorial Video")
                .contains("December 11, 2026 at 9:30 PM IST");
    }

    @Test
    void malformedJsonAndInvalidContractEventsRouteToDeadLetterTopic() throws Exception {
        Map<String, Object> dltConsumerProps = KafkaTestUtils.consumerProps(
                embeddedKafkaBroker, "dlt-verifier-" + UUID.randomUUID(), true
        );
        try (Consumer<String, String> dltConsumer = new DefaultKafkaConsumerFactory<>(
                dltConsumerProps, new StringDeserializer(), new StringDeserializer()).createConsumer();
             Producer<String, String> producer = createStringProducer()) {

            embeddedKafkaBroker.consumeFromAnEmbeddedTopic(dltConsumer, DLT_TOPIC);

            // 1. Malformed JSON should fail deserialization and publish raw bytes to DLT.
            producer.send(new ProducerRecord<>(TOPIC, "bad-key", "{not-valid-json")).get();
            ConsumerRecord<String, String> malformedDltRecord =
                    KafkaTestUtils.getSingleRecord(dltConsumer, DLT_TOPIC, Duration.ofSeconds(10));
            assertThat(malformedDltRecord.value()).isEqualTo("{not-valid-json");

            // 2. Contract-invalid event should fail validation and route to DLT without retries.
            TaskReminderEvent invalidEvent = new TaskReminderEvent(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "   ",
                    Instant.now(),
                    Instant.now(),
                    Instant.now(),
                    TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                    TaskReminderEvent.SUPPORTED_EVENT_VERSION
            );
            String invalidPayload = objectMapper.writeValueAsString(invalidEvent);
            producer.send(new ProducerRecord<>(TOPIC, invalidEvent.taskId().toString(), invalidPayload)).get();

            ConsumerRecord<String, String> invalidDltRecord =
                    KafkaTestUtils.getSingleRecord(dltConsumer, DLT_TOPIC, Duration.ofSeconds(10));
            assertThat(invalidDltRecord.value()).contains(invalidEvent.eventId().toString());
            assertThat(notificationRepository.count()).isZero();
        }
    }

    private Producer<String, String> createStringProducer() {
        Map<String, Object> props = KafkaTestUtils.producerProps(embeddedKafkaBroker);
        return new DefaultKafkaProducerFactory<>(props, new StringSerializer(), new StringSerializer())
                .createProducer();
    }

    private void awaitCondition(BooleanSupplier condition, Duration timeout, String message)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError(message);
    }
}
