package com.crewmate.notification.service;

import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.exception.InvalidTaskReminderEventException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskReminderConsumerTest {

    @Mock
    private NotificationService notificationService;

    private TaskReminderConsumer consumer;

    @BeforeEach
    void setUp() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        consumer = new TaskReminderConsumer(notificationService, validator);
    }

    @Test
    void consumeValidEventCreatesNotification() {
        TaskReminderEvent event = validEvent(UUID.randomUUID());
        when(notificationService.createTaskReminderNotification(event)).thenReturn(true);

        consumer.consume(event);

        verify(notificationService).createTaskReminderNotification(event);
    }

    @Test
    void consumeConcurrentDuplicateAbsorbsConstraintViolationWhenAlreadyProcessed() {
        UUID eventId = UUID.randomUUID();
        TaskReminderEvent event = validEvent(eventId);
        when(notificationService.createTaskReminderNotification(event))
                .thenThrow(new DataIntegrityViolationException("uk_notifications_event_id"));
        when(notificationService.isEventProcessed(eventId)).thenReturn(true);

        consumer.consume(event);

        verify(notificationService).isEventProcessed(eventId);
    }

    @Test
    void consumeRethrowsIntegrityExceptionWhenEventWasNotProcessed() {
        UUID eventId = UUID.randomUUID();
        TaskReminderEvent event = validEvent(eventId);
        when(notificationService.createTaskReminderNotification(event))
                .thenThrow(new DataIntegrityViolationException("Unexpected DB constraint"));
        when(notificationService.isEventProcessed(eventId)).thenReturn(false);

        assertThatThrownBy(() -> consumer.consume(event))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void consumeRejectsNullInvalidAndUnsupportedVersionEvents() {
        TaskReminderEvent blankTitle = new TaskReminderEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "  ",
                Instant.now(),
                Instant.now(),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
        TaskReminderEvent wrongType = new TaskReminderEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Edit Video",
                Instant.now(),
                Instant.now(),
                Instant.now(),
                "OtherEvent",
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
        TaskReminderEvent wrongVersion = new TaskReminderEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Edit Video",
                Instant.now(),
                Instant.now(),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                99
        );

        assertThatThrownBy(() -> consumer.consume(null))
                .isInstanceOf(InvalidTaskReminderEventException.class);
        assertThatThrownBy(() -> consumer.consume(blankTitle))
                .isInstanceOf(InvalidTaskReminderEventException.class);
        assertThatThrownBy(() -> consumer.consume(wrongType))
                .isInstanceOf(InvalidTaskReminderEventException.class);
        assertThatThrownBy(() -> consumer.consume(wrongVersion))
                .isInstanceOf(InvalidTaskReminderEventException.class);

        verifyNoInteractions(notificationService);
    }

    private TaskReminderEvent validEvent(UUID eventId) {
        return new TaskReminderEvent(
                eventId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Shoot Reel",
                Instant.parse("2026-12-10T18:00:00Z"),
                Instant.parse("2026-12-10T17:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
    }
}
