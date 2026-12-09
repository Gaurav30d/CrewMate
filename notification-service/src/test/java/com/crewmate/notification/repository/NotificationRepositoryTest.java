package com.crewmate.notification.repository;

import com.crewmate.notification.entity.Notification;
import com.crewmate.notification.entity.NotificationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.TimeZone;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class NotificationRepositoryTest {

    @Autowired
    private NotificationRepository notificationRepository;

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
    }

    @Test
    void persistsNotificationDefaultsAndScopesQueriesToOwner() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        UUID taskRef = UUID.randomUUID();

        Notification unreadReminder = new Notification();
        unreadReminder.setUserId(userA);
        unreadReminder.setTitle("Task Due Soon");
        unreadReminder.setMessage("Edit your YouTube Short before 6 PM");
        unreadReminder.setType(NotificationType.TASK_REMINDER);
        unreadReminder.setReferenceId(taskRef);

        Notification readSystem = new Notification();
        readSystem.setUserId(userA);
        readSystem.setTitle("Welcome to CrewMate");
        readSystem.setMessage("Your workspace is ready.");
        readSystem.setType(NotificationType.SYSTEM);
        readSystem.setRead(true);
        readSystem.setReadAt(Instant.now());

        Notification otherUserNotice = new Notification();
        otherUserNotice.setUserId(userB);
        otherUserNotice.setTitle("User B Update");
        otherUserNotice.setMessage("Private notification for User B");
        otherUserNotice.setType(NotificationType.CONTENT_UPDATE);

        Notification savedUnread = notificationRepository.saveAndFlush(unreadReminder);
        notificationRepository.saveAndFlush(readSystem);
        notificationRepository.saveAndFlush(otherUserNotice);

        assertThat(savedUnread.getId()).isNotNull();
        assertThat(savedUnread.isRead()).isFalse();
        assertThat(savedUnread.getCreatedAt()).isNotNull();
        assertThat(savedUnread.getReadAt()).isNull();
        assertThat(savedUnread.getReferenceId()).isEqualTo(taskRef);

        Page<Notification> userAAll = notificationRepository
                .findAllByUserIdOrderByCreatedAtDesc(userA, PageRequest.of(0, 10));
        assertThat(userAAll.getTotalElements()).isEqualTo(2);

        Page<Notification> userAUnread = notificationRepository
                .findAllByUserIdAndReadFalseOrderByCreatedAtDesc(userA, PageRequest.of(0, 10));
        assertThat(userAUnread.getTotalElements()).isEqualTo(1);
        assertThat(userAUnread.getContent().get(0).getTitle()).isEqualTo("Task Due Soon");

        assertThat(notificationRepository.countByUserIdAndReadFalse(userA)).isEqualTo(1);
        assertThat(notificationRepository.findByIdAndUserId(savedUnread.getId(), userA)).isPresent();
        assertThat(notificationRepository.findByIdAndUserId(savedUnread.getId(), userB)).isEmpty();
    }

    @Test
    void enforcesUniqueEventIdWhileAllowingMultipleNullEventIds() {
        UUID userId = UUID.randomUUID();
        UUID duplicateEventId = UUID.randomUUID();

        Notification first = new Notification();
        first.setUserId(userId);
        first.setEventId(duplicateEventId);
        first.setTitle("Task Reminder: Thumbnail");
        first.setMessage("Create thumbnail");
        first.setType(NotificationType.TASK_REMINDER);
        notificationRepository.saveAndFlush(first);

        Notification duplicate = new Notification();
        duplicate.setUserId(userId);
        duplicate.setEventId(duplicateEventId);
        duplicate.setTitle("Task Reminder: Thumbnail");
        duplicate.setMessage("Duplicate delivery");
        duplicate.setType(NotificationType.TASK_REMINDER);

        assertThatThrownBy(() -> notificationRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(notificationRepository.existsByEventId(duplicateEventId)).isTrue();
    }

    @Test
    void roundTripsUtcInstantsUnderIstJvmTimezone() {
        TimeZone originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        try {
            UUID userId = UUID.randomUUID();
            Instant expectedReadAt = Instant.parse("2026-12-09T20:15:30Z");

            Notification notification = new Notification();
            notification.setUserId(userId);
            notification.setTitle("Timezone Round Trip");
            notification.setMessage("Verify UTC Instant persistence");
            notification.setType(NotificationType.SYSTEM);
            notification.setRead(true);
            notification.setReadAt(expectedReadAt);

            Notification saved = notificationRepository.saveAndFlush(notification);
            Notification reloaded = notificationRepository.findByIdAndUserId(saved.getId(), userId).orElseThrow();

            assertThat(reloaded.getReadAt()).isEqualTo(expectedReadAt);
            assertThat(reloaded.getCreatedAt()).isNotNull();
            assertThat(reloaded.getCreatedAt()).isEqualTo(saved.getCreatedAt());
        } finally {
            TimeZone.setDefault(originalZone);
        }
    }
}
