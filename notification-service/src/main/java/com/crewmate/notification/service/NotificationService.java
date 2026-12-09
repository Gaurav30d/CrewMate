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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles notification management operations scoped strictly to the authenticated user.
 */
@Service
public class NotificationService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_TITLE_LENGTH = 200;
    private static final int MAX_MESSAGE_LENGTH = 2000;

    private final NotificationRepository notificationRepository;
    private final EmailDeliveryRepository emailDeliveryRepository;
    private final TaskReminderEmailComposer emailComposer;

    public NotificationService(
            NotificationRepository notificationRepository,
            EmailDeliveryRepository emailDeliveryRepository,
            TaskReminderEmailComposer emailComposer
    ) {
        this.notificationRepository = notificationRepository;
        this.emailDeliveryRepository = emailDeliveryRepository;
        this.emailComposer = emailComposer;
    }

    /**
     * Temporary creation method supporting manual Bruno testing before Kafka event consumption is added.
     */
    @Transactional
    public NotificationResponse createNotification(UUID userId, CreateNotificationRequest request) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setTitle(request.title());
        notification.setMessage(request.message());
        notification.setType(request.type());
        notification.setReferenceId(request.referenceId());
        notification.setRead(false);

        Notification saved = notificationRepository.saveAndFlush(notification);
        return toResponse(saved);
    }

    /**
     * Persists an in-app task reminder notification and enqueues an email outbox record
     * atomically within the same database transaction, enforcing independent channel idempotency
     * on {@code eventId}.
     *
     * @return {@code true} if at least one channel persisted a new record, {@code false} if already processed
     */
    @Transactional
    public boolean createTaskReminderNotification(TaskReminderEvent event) {
        Optional<Notification> existingNotification = notificationRepository.findByEventId(event.eventId());
        boolean notificationCreated = false;
        UUID notificationId;

        if (existingNotification.isPresent()) {
            notificationId = existingNotification.get().getId();
        } else {
            Notification notification = new Notification();
            notification.setUserId(event.userId());
            notification.setEventId(event.eventId());
            notification.setTitle(buildReminderTitle(event.taskTitle()));
            notification.setMessage(buildReminderMessage(event));
            notification.setType(NotificationType.TASK_REMINDER);
            notification.setReferenceId(event.taskId());
            notification.setRead(false);

            Notification savedNotification = notificationRepository.saveAndFlush(notification);
            notificationId = savedNotification.getId();
            notificationCreated = true;
        }

        boolean emailEnqueued = false;
        if (!emailDeliveryRepository.existsByEventId(event.eventId())) {
            TaskReminderEmailComposer.EmailContent content = emailComposer.compose(event);

            EmailDelivery emailDelivery = new EmailDelivery();
            emailDelivery.setEventId(event.eventId());
            emailDelivery.setNotificationId(notificationId);
            emailDelivery.setUserId(event.userId());
            emailDelivery.setTaskId(event.taskId());
            emailDelivery.setSubject(content.subject());
            emailDelivery.setBody(content.body());
            emailDelivery.setStatus(EmailDeliveryStatus.PENDING);
            emailDelivery.setRetryCount(0);

            emailDeliveryRepository.saveAndFlush(emailDelivery);
            emailEnqueued = true;
        }

        return notificationCreated || emailEnqueued;
    }

    @Transactional(readOnly = true)
    public boolean isEventProcessed(UUID eventId) {
        return eventId != null
                && notificationRepository.existsByEventId(eventId)
                && emailDeliveryRepository.existsByEventId(eventId);
    }

    @Transactional(readOnly = true)
    public PagedResponse<NotificationResponse> listNotifications(UUID userId, int page, int size) {
        Pageable pageable = buildPageable(page, size);
        Page<Notification> notificationPage = notificationRepository
                .findAllByUserIdOrderByCreatedAtDesc(userId, pageable);
        return toPagedResponse(notificationPage);
    }

    @Transactional(readOnly = true)
    public PagedResponse<NotificationResponse> listUnreadNotifications(UUID userId, int page, int size) {
        Pageable pageable = buildPageable(page, size);
        Page<Notification> notificationPage = notificationRepository
                .findAllByUserIdAndReadFalseOrderByCreatedAtDesc(userId, pageable);
        return toPagedResponse(notificationPage);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse getUnreadCount(UUID userId) {
        return new UnreadCountResponse(notificationRepository.countByUserIdAndReadFalse(userId));
    }

    @Transactional
    public NotificationResponse markAsRead(UUID userId, UUID notificationId) {
        Notification notification = findOwnedNotification(userId, notificationId);
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notification = notificationRepository.saveAndFlush(notification);
        }
        return toResponse(notification);
    }

    @Transactional
    public MarkAllReadResponse markAllAsRead(UUID userId) {
        int updatedCount = notificationRepository.markAllAsReadByUserId(userId, Instant.now());
        return new MarkAllReadResponse(updatedCount);
    }

    @Transactional
    public void deleteNotification(UUID userId, UUID notificationId) {
        Notification notification = findOwnedNotification(userId, notificationId);
        notificationRepository.delete(notification);
    }

    private Notification findOwnedNotification(UUID userId, UUID notificationId) {
        return notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
    }

    private Pageable buildPageable(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(safePage, safeSize);
    }

    private PagedResponse<NotificationResponse> toPagedResponse(Page<Notification> notificationPage) {
        return new PagedResponse<>(
                notificationPage.getContent().stream().map(this::toResponse).toList(),
                notificationPage.getNumber(),
                notificationPage.getSize(),
                notificationPage.getTotalElements(),
                notificationPage.getTotalPages(),
                notificationPage.isLast()
        );
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getUserId(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getType(),
                notification.getReferenceId(),
                notification.isRead(),
                notification.getCreatedAt(),
                notification.getReadAt()
        );
    }

    private String buildReminderTitle(String taskTitle) {
        String rawTitle = "Task Reminder: " + taskTitle.trim();
        return truncate(rawTitle, MAX_TITLE_LENGTH);
    }

    private String buildReminderMessage(TaskReminderEvent event) {
        String baseMessage = "Reminder for task \"" + event.taskTitle().trim() + "\"";
        String formattedDueAt = IstDateTimeFormatter.format(event.dueAt());
        String fullMessage = formattedDueAt != null
                ? baseMessage + " (due at " + formattedDueAt + ")."
                : baseMessage + ".";
        return truncate(fullMessage, MAX_MESSAGE_LENGTH);
    }

    private String truncate(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
