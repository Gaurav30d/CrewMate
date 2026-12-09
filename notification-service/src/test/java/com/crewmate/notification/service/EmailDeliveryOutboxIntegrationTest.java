package com.crewmate.notification.service;

import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
import com.crewmate.notification.entity.Notification;
import com.crewmate.notification.entity.NotificationType;
import com.crewmate.notification.repository.EmailDeliveryRepository;
import com.crewmate.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@ActiveProfiles("test")
class EmailDeliveryOutboxIntegrationTest {

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private NotificationRepository notificationRepository;

    @MockitoSpyBean
    private EmailDeliveryRepository emailDeliveryRepository;

    @BeforeEach
    void setUp() {
        reset(emailDeliveryRepository);
        emailDeliveryRepository.deleteAll();
        notificationRepository.deleteAll();
    }

    @Test
    void failureWhenPersistingEmailDeliveryRollsBackInAppNotification() {
        UUID eventId = UUID.randomUUID();
        TaskReminderEvent event = buildEvent(eventId, UUID.randomUUID(), UUID.randomUUID(), "Publish Reel");

        doThrow(new RuntimeException("Simulated email outbox DB failure"))
                .when(emailDeliveryRepository).saveAndFlush(any(EmailDelivery.class));

        assertThatThrownBy(() -> notificationService.createTaskReminderNotification(event))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated email outbox DB failure");

        assertThat(notificationRepository.existsByEventId(eventId)).isFalse();
        assertThat(emailDeliveryRepository.existsByEventId(eventId)).isFalse();
        assertThat(notificationRepository.count()).isZero();
        assertThat(emailDeliveryRepository.count()).isZero();
    }

    @Test
    void enforcesUniqueEventIdAndIndependentChannelIdempotency() {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();

        // Pre-exist in-app notification without email delivery record
        Notification existing = new Notification();
        existing.setUserId(userId);
        existing.setEventId(eventId);
        existing.setTitle("Task Reminder: Existing Notice");
        existing.setMessage("Already stored");
        existing.setType(NotificationType.TASK_REMINDER);
        existing.setReferenceId(taskId);
        Notification savedNotification = notificationRepository.saveAndFlush(existing);

        TaskReminderEvent event = buildEvent(eventId, taskId, userId, "Existing Notice");
        boolean changed = notificationService.createTaskReminderNotification(event);

        assertThat(changed).isTrue();
        assertThat(notificationRepository.count()).isEqualTo(1);
        assertThat(emailDeliveryRepository.count()).isEqualTo(1);

        EmailDelivery createdEmail = emailDeliveryRepository.findByEventId(eventId).orElseThrow();
        assertThat(createdEmail.getNotificationId()).isEqualTo(savedNotification.getId());
        assertThat(createdEmail.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);

        // Unique constraint blocks duplicate email outbox inserts directly as well
        EmailDelivery duplicateEmail = new EmailDelivery();
        duplicateEmail.setEventId(eventId);
        duplicateEmail.setUserId(userId);
        duplicateEmail.setSubject("Duplicate");
        duplicateEmail.setBody("Duplicate");
        assertThatThrownBy(() -> emailDeliveryRepository.saveAndFlush(duplicateEmail))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private TaskReminderEvent buildEvent(UUID eventId, UUID taskId, UUID userId, String taskTitle) {
        return new TaskReminderEvent(
                eventId,
                taskId,
                userId,
                taskTitle,
                Instant.parse("2026-12-12T15:00:00Z"),
                Instant.parse("2026-12-12T14:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
    }
}
