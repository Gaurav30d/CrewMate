package com.crewmate.notification.service;

import com.crewmate.notification.config.EmailProperties;
import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
import com.crewmate.notification.entity.Notification;
import com.crewmate.notification.entity.NotificationType;
import com.crewmate.notification.repository.EmailDeliveryRepository;
import com.crewmate.notification.repository.NotificationRepository;
import com.sun.net.httpserver.HttpServer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=true",
        "crewmate.email.enabled=true"
})
@EmbeddedKafka(topics = {"task-reminders", "task-reminders-dlt"}, partitions = 1)
@ActiveProfiles("test")
class TaskReminderEndToEndEmailIntegrationTest {

    private static final String TOPIC = "task-reminders";
    private static final String TEST_INTERNAL_SECRET = "test-only-crewmate-internal-secret-key-32-bytes";

    private static final HttpServer MOCK_AUTH_SERVER;
    private static final Map<UUID, MockAuthOutcome> USER_EMAIL_RESPONSES = new ConcurrentHashMap<>();
    private static final Map<UUID, AtomicInteger> AUTH_LOOKUP_COUNTS = new ConcurrentHashMap<>();

    static {
        try {
            MOCK_AUTH_SERVER = HttpServer.create(new InetSocketAddress(0), 0);
            MOCK_AUTH_SERVER.createContext("/api/internal/users/", exchange -> {
                String secret = exchange.getRequestHeaders().getFirst(AuthUserEmailClient.INTERNAL_SECRET_HEADER);
                if (!TEST_INTERNAL_SECRET.equals(secret)) {
                    byte[] body = "{\"status\":401}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(401, body.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(body);
                    }
                    return;
                }

                String path = exchange.getRequestURI().getPath();
                String[] parts = path.split("/");
                // /api/internal/users/{userId}/email -> ["", "api", "internal", "users", "{userId}", "email"]
                UUID userId = UUID.fromString(parts[4]);
                AUTH_LOOKUP_COUNTS.computeIfAbsent(userId, ignored -> new AtomicInteger()).incrementAndGet();

                MockAuthOutcome outcome = USER_EMAIL_RESPONSES.get(userId);
                if (outcome == null || outcome.statusCode() == 404) {
                    byte[] body = "{\"status\":404,\"message\":\"User not found\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(404, body.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(body);
                    }
                    return;
                }

                byte[] body = ("{\"userId\":\"" + userId + "\",\"email\":\"" + outcome.email() + "\"}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(outcome.statusCode(), body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
            });
            MOCK_AUTH_SERVER.start();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to start mock Auth HTTP server", ex);
        }
    }

    @DynamicPropertySource
    static void registerDynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("crewmate.auth-client.base-url",
                () -> "http://localhost:" + MOCK_AUTH_SERVER.getAddress().getPort());
    }

    @AfterAll
    static void stopMockAuthServer() {
        MOCK_AUTH_SERVER.stop(0);
    }

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private EmailDeliveryRepository emailDeliveryRepository;

    @Autowired
    private EmailOutboxService emailOutboxService;

    @Autowired
    private AuthUserEmailClient authUserEmailClient;

    @Autowired
    private EmailSender emailSender;

    @Autowired
    private EmailDeliveryPublisher emailDeliveryPublisher;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private KafkaListenerEndpointRegistry listenerRegistry;

    @MockitoBean
    private JavaMailSender javaMailSender;

    private final ObjectMapper objectMapper = JacksonMapperUtils.enhancedJsonMapper();

    @BeforeEach
    void setUp() {
        reset(javaMailSender);
        USER_EMAIL_RESPONSES.clear();
        AUTH_LOOKUP_COUNTS.clear();
        emailDeliveryRepository.deleteAll();
        notificationRepository.deleteAll();
        for (MessageListenerContainer container : listenerRegistry.getListenerContainers()) {
            ContainerTestUtils.waitForAssignment(container, 1);
        }
    }

    @Test
    void fullPipelineDeliversEmailOnceDeduplicatesKafkaReplaysAndIgnoresRepeatedPolling() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        USER_EMAIL_RESPONSES.put(userId, new MockAuthOutcome(200, "creator@example.com"));

        TaskReminderEvent event = buildEvent(eventId, taskId, userId, "Record E2E Short");
        String payload = objectMapper.writeValueAsString(event);

        try (Producer<String, String> producer = createStringProducer()) {
            producer.send(new ProducerRecord<>(TOPIC, taskId.toString(), payload)).get();
        }

        awaitCondition(
                () -> notificationRepository.existsByEventId(eventId)
                        && emailDeliveryRepository.existsByEventId(eventId),
                Duration.ofSeconds(10),
                "Expected Kafka consumer to persist both in-app notification and email outbox record"
        );

        assertThat(notificationRepository.count()).isEqualTo(1);
        assertThat(emailDeliveryRepository.count()).isEqualTo(1);

        // Publish through Auth HTTP lookup -> SmtpEmailSender -> mocked JavaMailSender
        assertThat(emailDeliveryPublisher.publishPendingEmails()).isEqualTo(1);

        ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender, times(1)).send(mailCaptor.capture());
        SimpleMailMessage sentMail = mailCaptor.getValue();
        assertThat(sentMail.getFrom()).isEqualTo("noreply@crewmate.test");
        assertThat(sentMail.getTo()).containsExactly("creator@example.com");
        assertThat(sentMail.getSubject()).isEqualTo("Task Reminder: Record E2E Short");
        assertThat(sentMail.getText()).contains("Record E2E Short").contains("CrewMate");

        EmailDelivery delivered = emailDeliveryRepository.findByEventId(eventId).orElseThrow();
        assertThat(delivered.getStatus()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(delivered.getRecipientEmail()).isEqualTo("creator@example.com");
        assertThat(delivered.getSentAt()).isNotNull();
        assertThat(AUTH_LOOKUP_COUNTS.get(userId).get()).isEqualTo(1);

        // Repeated publisher polling does not resend SENT records.
        assertThat(emailDeliveryPublisher.publishPendingEmails()).isZero();
        verify(javaMailSender, times(1)).send(any(SimpleMailMessage.class));

        // Duplicate Kafka event followed by a second distinct event must not create duplicate records.
        UUID fenceEventId = UUID.randomUUID();
        UUID fenceUserId = UUID.randomUUID();
        USER_EMAIL_RESPONSES.put(fenceUserId, new MockAuthOutcome(200, "fence@example.com"));
        TaskReminderEvent fenceEvent = buildEvent(fenceEventId, UUID.randomUUID(), fenceUserId, "Fence Task");

        try (Producer<String, String> producer = createStringProducer()) {
            producer.send(new ProducerRecord<>(TOPIC, taskId.toString(), payload)).get();
            producer.send(new ProducerRecord<>(TOPIC, fenceEvent.taskId().toString(),
                    objectMapper.writeValueAsString(fenceEvent))).get();
        }

        awaitCondition(
                () -> notificationRepository.existsByEventId(fenceEventId)
                        && emailDeliveryRepository.existsByEventId(fenceEventId),
                Duration.ofSeconds(10),
                "Expected consumer to advance past duplicate event to fence event"
        );

        assertThat(notificationRepository.count()).isEqualTo(2);
        assertThat(emailDeliveryRepository.count()).isEqualTo(2);
    }

    @Test
    void transientSmtpFailureRetriesAndSucceedsWhileAuth404FailsWithoutAffectingInAppNotification()
            throws Exception {
        UUID retryEventId = UUID.randomUUID();
        UUID retryTaskId = UUID.randomUUID();
        UUID retryUserId = UUID.randomUUID();
        USER_EMAIL_RESPONSES.put(retryUserId, new MockAuthOutcome(200, "retry@example.com"));

        UUID missingEventId = UUID.randomUUID();
        UUID missingTaskId = UUID.randomUUID();
        UUID missingUserId = UUID.randomUUID();
        USER_EMAIL_RESPONSES.put(missingUserId, new MockAuthOutcome(404, null));

        try (Producer<String, String> producer = createStringProducer()) {
            producer.send(new ProducerRecord<>(TOPIC, retryTaskId.toString(),
                    objectMapper.writeValueAsString(buildEvent(retryEventId, retryTaskId, retryUserId, "Retry Email Task")))).get();
            producer.send(new ProducerRecord<>(TOPIC, missingTaskId.toString(),
                    objectMapper.writeValueAsString(buildEvent(missingEventId, missingTaskId, missingUserId, "Missing User Task")))).get();
        }

        awaitCondition(
                () -> emailDeliveryRepository.existsByEventId(retryEventId)
                        && emailDeliveryRepository.existsByEventId(missingEventId),
                Duration.ofSeconds(10),
                "Expected both Kafka events to be persisted in notification DB"
        );

        // First SMTP call fails transiently; subsequent call succeeds.
        doThrow(new MailSendException("Simulated SMTP timeout"))
                .doNothing()
                .when(javaMailSender).send(any(SimpleMailMessage.class));

        assertThat(emailDeliveryPublisher.publishPendingEmails()).isZero();

        EmailDelivery retryPending = emailDeliveryRepository.findByEventId(retryEventId).orElseThrow();
        assertThat(retryPending.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);
        assertThat(retryPending.getRetryCount()).isEqualTo(1);
        assertThat(retryPending.getRecipientEmail()).isEqualTo("retry@example.com");

        EmailDelivery missingFailed = emailDeliveryRepository.findByEventId(missingEventId).orElseThrow();
        assertThat(missingFailed.getStatus()).isEqualTo(EmailDeliveryStatus.FAILED);
        assertThat(missingFailed.getRetryCount()).isEqualTo(1);

        // Wait past 100ms test backoff and re-poll: cached email avoids second Auth HTTP lookup.
        Thread.sleep(150);
        assertThat(emailDeliveryPublisher.publishPendingEmails()).isEqualTo(1);

        EmailDelivery retrySent = emailDeliveryRepository.findByEventId(retryEventId).orElseThrow();
        assertThat(retrySent.getStatus()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(AUTH_LOOKUP_COUNTS.get(retryUserId).get()).isEqualTo(1);

        // In-app notifications remain intact and single for both events despite email failures/retries.
        Notification retryInApp = notificationRepository.findByEventId(retryEventId).orElseThrow();
        Notification missingInApp = notificationRepository.findByEventId(missingEventId).orElseThrow();
        assertThat(retryInApp.getType()).isEqualTo(NotificationType.TASK_REMINDER);
        assertThat(missingInApp.getType()).isEqualTo(NotificationType.TASK_REMINDER);
        assertThat(notificationRepository.count()).isEqualTo(2);
    }

    @Test
    void restartWithPendingDeliverySucceedsLaterAndDisabledEmailSendsNothing() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        USER_EMAIL_RESPONSES.put(userId, new MockAuthOutcome(200, "restart@example.com"));

        try (Producer<String, String> producer = createStringProducer()) {
            producer.send(new ProducerRecord<>(TOPIC, taskId.toString(),
                    objectMapper.writeValueAsString(buildEvent(eventId, taskId, userId, "Restart Recovery Task")))).get();
        }

        awaitCondition(
                () -> notificationRepository.existsByEventId(eventId)
                        && emailDeliveryRepository.existsByEventId(eventId),
                Duration.ofSeconds(10),
                "Expected PENDING email delivery to be persisted"
        );

        // While email sending is disabled, publisher does not call Auth or SMTP and row stays PENDING.
        EmailDeliveryPublisher disabledPublisher = new EmailDeliveryPublisher(
                new EmailProperties(false, "noreply@crewmate.test"),
                emailOutboxService,
                authUserEmailClient,
                emailSender,
                10,
                3,
                100L,
                2000L,
                1000L
        );
        assertThat(disabledPublisher.publishPendingEmails()).isZero();
        verifyNoInteractions(javaMailSender);
        assertThat(emailDeliveryRepository.findByEventId(eventId).orElseThrow().getStatus())
                .isEqualTo(EmailDeliveryStatus.PENDING);

        // Simulate restart / re-enabling email publisher: pending delivery is picked up and delivered.
        assertThat(emailDeliveryPublisher.publishPendingEmails()).isEqualTo(1);
        verify(javaMailSender, times(1)).send(any(SimpleMailMessage.class));
        assertThat(emailDeliveryRepository.findByEventId(eventId).orElseThrow().getStatus())
                .isEqualTo(EmailDeliveryStatus.SENT);
    }

    private TaskReminderEvent buildEvent(UUID eventId, UUID taskId, UUID userId, String title) {
        return new TaskReminderEvent(
                eventId,
                taskId,
                userId,
                title,
                Instant.parse("2026-12-20T14:00:00Z"),
                Instant.parse("2026-12-20T13:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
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

    private record MockAuthOutcome(int statusCode, String email) {
    }
}
