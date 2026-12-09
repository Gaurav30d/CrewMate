package com.crewmate.notification.service;

import com.crewmate.notification.dto.CreateNotificationRequest;
import com.crewmate.notification.dto.MarkAllReadResponse;
import com.crewmate.notification.dto.NotificationResponse;
import com.crewmate.notification.dto.PagedResponse;
import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.dto.UnreadCountResponse;
import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
import com.crewmate.notification.entity.Notification;
import com.crewmate.notification.entity.NotificationType;
import com.crewmate.notification.exception.ResourceNotFoundException;
import com.crewmate.notification.repository.EmailDeliveryRepository;
import com.crewmate.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private EmailDeliveryRepository emailDeliveryRepository;

    @Spy
    private TaskReminderEmailComposer emailComposer = new TaskReminderEmailComposer();

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void createNotificationPersistsUnreadForUser() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        UUID refId = UUID.randomUUID();

        when(notificationRepository.saveAndFlush(any(Notification.class))).thenAnswer(invocation -> {
            Notification entity = invocation.getArgument(0);
            entity.setId(notificationId);
            entity.setCreatedAt(Instant.now());
            return entity;
        });

        CreateNotificationRequest request = new CreateNotificationRequest(
                "  Task Due  ",
                "  Finish editing reel  ",
                NotificationType.TASK_REMINDER,
                refId
        );

        NotificationResponse response = notificationService.createNotification(userId, request);

        assertThat(response.id()).isEqualTo(notificationId);
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.title()).isEqualTo("Task Due");
        assertThat(response.message()).isEqualTo("Finish editing reel");
        assertThat(response.type()).isEqualTo(NotificationType.TASK_REMINDER);
        assertThat(response.referenceId()).isEqualTo(refId);
        assertThat(response.read()).isFalse();
        assertThat(response.readAt()).isNull();
    }

    @Test
    void listAndUnreadClampPageBoundsAndReturnCount() {
        UUID userId = UUID.randomUUID();
        Notification item = buildNotification(UUID.randomUUID(), userId, false, null);

        when(notificationRepository.findAllByUserIdOrderByCreatedAtDesc(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(item)));
        when(notificationRepository.findAllByUserIdAndReadFalseOrderByCreatedAtDesc(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(item)));
        when(notificationRepository.countByUserIdAndReadFalse(userId)).thenReturn(3L);

        PagedResponse<NotificationResponse> all = notificationService.listNotifications(userId, -1, 500);
        PagedResponse<NotificationResponse> unread = notificationService.listUnreadNotifications(userId, 0, 10);
        UnreadCountResponse count = notificationService.getUnreadCount(userId);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(notificationRepository).findAllByUserIdOrderByCreatedAtDesc(eq(userId), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);

        assertThat(all.content()).hasSize(1);
        assertThat(unread.content()).hasSize(1);
        assertThat(count.unreadCount()).isEqualTo(3L);
    }

    @Test
    void markAsReadSetsReadAtAndIsIdempotentWhenAlreadyRead() {
        UUID userId = UUID.randomUUID();
        UUID unreadId = UUID.randomUUID();
        Notification unread = buildNotification(unreadId, userId, false, null);

        when(notificationRepository.findByIdAndUserId(unreadId, userId)).thenReturn(Optional.of(unread));
        when(notificationRepository.saveAndFlush(unread)).thenReturn(unread);

        NotificationResponse marked = notificationService.markAsRead(userId, unreadId);
        assertThat(marked.read()).isTrue();
        assertThat(marked.readAt()).isNotNull();

        UUID alreadyReadId = UUID.randomUUID();
        Instant originalReadAt = Instant.parse("2026-12-01T10:00:00Z");
        Notification alreadyRead = buildNotification(alreadyReadId, userId, true, originalReadAt);
        when(notificationRepository.findByIdAndUserId(alreadyReadId, userId)).thenReturn(Optional.of(alreadyRead));

        NotificationResponse idempotentResponse = notificationService.markAsRead(userId, alreadyReadId);
        assertThat(idempotentResponse.read()).isTrue();
        assertThat(idempotentResponse.readAt()).isEqualTo(originalReadAt);
        verify(notificationRepository, never()).saveAndFlush(alreadyRead);
    }

    @Test
    void markAllAsReadAndDeleteEnforceOwnership() {
        UUID userId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();

        when(notificationRepository.markAllAsReadByUserId(eq(userId), any(Instant.class))).thenReturn(4);
        when(notificationRepository.findByIdAndUserId(missingId, userId)).thenReturn(Optional.empty());

        MarkAllReadResponse markAllResponse = notificationService.markAllAsRead(userId);
        assertThat(markAllResponse.updatedCount()).isEqualTo(4);

        assertThatThrownBy(() -> notificationService.markAsRead(userId, missingId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Notification not found");

        assertThatThrownBy(() -> notificationService.deleteNotification(userId, missingId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Notification not found");
    }

    @Test
    void createTaskReminderNotificationPersistsOncePerEventId() {
        UUID eventId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        Instant dueAt = Instant.parse("2026-12-10T18:00:00Z");

        TaskReminderEvent event = new TaskReminderEvent(
                eventId,
                taskId,
                userId,
                "Record Podcast Intro",
                dueAt,
                dueAt.minusSeconds(3600),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );

        Notification existing = new Notification();
        existing.setId(notificationId);
        when(notificationRepository.findByEventId(eventId))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(notificationRepository.saveAndFlush(any(Notification.class))).thenAnswer(invocation -> {
            Notification savedEntity = invocation.getArgument(0);
            savedEntity.setId(notificationId);
            return savedEntity;
        });
        when(emailDeliveryRepository.existsByEventId(eventId)).thenReturn(false).thenReturn(true);
        when(emailDeliveryRepository.saveAndFlush(any(EmailDelivery.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        boolean firstResult = notificationService.createTaskReminderNotification(event);
        boolean duplicateResult = notificationService.createTaskReminderNotification(event);

        assertThat(firstResult).isTrue();
        assertThat(duplicateResult).isFalse();

        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(notificationCaptor.capture());
        Notification savedNotification = notificationCaptor.getValue();
        assertThat(savedNotification.getEventId()).isEqualTo(eventId);
        assertThat(savedNotification.getUserId()).isEqualTo(userId);
        assertThat(savedNotification.getReferenceId()).isEqualTo(taskId);
        assertThat(savedNotification.getType()).isEqualTo(NotificationType.TASK_REMINDER);
        assertThat(savedNotification.getTitle()).isEqualTo("Task Reminder: Record Podcast Intro");
        assertThat(savedNotification.getMessage())
                .isEqualTo("Reminder for task \"Record Podcast Intro\" (due at December 10, 2026 at 11:30 PM IST).");
        assertThat(savedNotification.isRead()).isFalse();

        ArgumentCaptor<EmailDelivery> emailCaptor = ArgumentCaptor.forClass(EmailDelivery.class);
        verify(emailDeliveryRepository).saveAndFlush(emailCaptor.capture());
        EmailDelivery savedEmail = emailCaptor.getValue();
        assertThat(savedEmail.getEventId()).isEqualTo(eventId);
        assertThat(savedEmail.getNotificationId()).isEqualTo(notificationId);
        assertThat(savedEmail.getUserId()).isEqualTo(userId);
        assertThat(savedEmail.getTaskId()).isEqualTo(taskId);
        assertThat(savedEmail.getRecipientEmail()).isNull();
        assertThat(savedEmail.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);
        assertThat(savedEmail.getSubject()).isEqualTo("Task Reminder: Record Podcast Intro");
        assertThat(savedEmail.getBody())
                .contains("Record Podcast Intro")
                .contains("Due Date: December 10, 2026 at 11:30 PM IST");
    }

    @Test
    void createTaskReminderNotificationFormatsMidnightRolloverAndHandlesNullDueAt() {
        UUID rolloverEventId = UUID.randomUUID();
        UUID nullDueEventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID rolloverNotifId = UUID.randomUUID();
        UUID nullDueNotifId = UUID.randomUUID();

        TaskReminderEvent rolloverEvent = new TaskReminderEvent(
                rolloverEventId,
                UUID.randomUUID(),
                userId,
                "Morning Upload",
                Instant.parse("2026-12-09T20:15:00Z"),
                Instant.parse("2026-12-09T19:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
        TaskReminderEvent nullDueEvent = new TaskReminderEvent(
                nullDueEventId,
                UUID.randomUUID(),
                userId,
                "Unscheduled Task",
                null,
                Instant.parse("2026-12-09T19:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );

        when(notificationRepository.findByEventId(any(UUID.class))).thenReturn(Optional.empty());
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> {
                    Notification entity = invocation.getArgument(0);
                    entity.setId(rolloverEventId.equals(entity.getEventId()) ? rolloverNotifId : nullDueNotifId);
                    return entity;
                });
        when(emailDeliveryRepository.existsByEventId(any(UUID.class))).thenReturn(false);
        when(emailDeliveryRepository.saveAndFlush(any(EmailDelivery.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(notificationService.createTaskReminderNotification(rolloverEvent)).isTrue();
        assertThat(notificationService.createTaskReminderNotification(nullDueEvent)).isTrue();

        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, org.mockito.Mockito.times(2)).saveAndFlush(notificationCaptor.capture());
        List<Notification> savedNotifications = notificationCaptor.getAllValues();
        assertThat(savedNotifications.get(0).getMessage())
                .isEqualTo("Reminder for task \"Morning Upload\" (due at December 10, 2026 at 1:45 AM IST).");
        assertThat(savedNotifications.get(1).getMessage())
                .isEqualTo("Reminder for task \"Unscheduled Task\".");

        ArgumentCaptor<EmailDelivery> emailCaptor = ArgumentCaptor.forClass(EmailDelivery.class);
        verify(emailDeliveryRepository, org.mockito.Mockito.times(2)).saveAndFlush(emailCaptor.capture());
        List<EmailDelivery> savedEmails = emailCaptor.getAllValues();
        assertThat(savedEmails.get(0).getBody())
                .contains("Due Date: December 10, 2026 at 1:45 AM IST");
        assertThat(savedEmails.get(1).getBody())
                .contains("Due Date: Not specified");
    }

    private Notification buildNotification(UUID id, UUID userId, boolean read, Instant readAt) {
        Notification notification = new Notification();
        notification.setId(id);
        notification.setUserId(userId);
        notification.setTitle("Title");
        notification.setMessage("Message");
        notification.setType(NotificationType.SYSTEM);
        notification.setRead(read);
        notification.setCreatedAt(Instant.now());
        notification.setReadAt(readAt);
        return notification;
    }
}
