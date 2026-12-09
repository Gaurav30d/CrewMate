package com.crewmate.notification.service;

import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.exception.InvalidTaskReminderEventException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.UUID;

/**
 * Consumes task reminder events from Kafka and delegates idempotent notification creation.
 */
@Service
public class TaskReminderConsumer {

    private static final Logger log = LoggerFactory.getLogger(TaskReminderConsumer.class);

    private final NotificationService notificationService;
    private final Validator validator;

    public TaskReminderConsumer(NotificationService notificationService, Validator validator) {
        this.notificationService = notificationService;
        this.validator = validator;
    }

    @KafkaListener(
            topics = "${crewmate.kafka.topics.task-reminders:task-reminders}",
            groupId = "${spring.kafka.consumer.group-id:crewmate-notification-group}",
            containerFactory = "taskReminderKafkaListenerContainerFactory"
    )
    public void consume(TaskReminderEvent event) {
        validateEvent(event);

        UUID eventId = event.eventId();
        UUID taskId = event.taskId();

        try {
            boolean created = notificationService.createTaskReminderNotification(event);
            if (created) {
                log.info("Processed task reminder eventId={} taskId={}", eventId, taskId);
            } else {
                log.info("Skipped duplicate task reminder eventId={} taskId={}", eventId, taskId);
            }
        } catch (DataIntegrityViolationException ex) {
            if (notificationService.isEventProcessed(eventId)) {
                log.info("Skipped concurrent duplicate task reminder eventId={} taskId={}", eventId, taskId);
                return;
            }
            log.error("Persistence integrity failure processing eventId={} taskId={}: {}",
                    eventId, taskId, ex.getMessage());
            throw ex;
        }
    }

    private void validateEvent(TaskReminderEvent event) {
        if (event == null) {
            log.warn("Rejected null task reminder event");
            throw new InvalidTaskReminderEventException("TaskReminderEvent payload must not be null");
        }

        Set<ConstraintViolation<TaskReminderEvent>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            log.warn("Rejected invalid task reminder eventId={} taskId={} with {} validation violation(s)",
                    event.eventId(), event.taskId(), violations.size());
            throw new InvalidTaskReminderEventException("Invalid TaskReminderEvent payload");
        }

        if (!TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE.equals(event.eventType())) {
            log.warn("Rejected unsupported eventType for eventId={} taskId={}", event.eventId(), event.taskId());
            throw new InvalidTaskReminderEventException("Unsupported eventType: " + event.eventType());
        }

        if (event.eventVersion() != TaskReminderEvent.SUPPORTED_EVENT_VERSION) {
            log.warn("Rejected unsupported eventVersion={} for eventId={} taskId={}",
                    event.eventVersion(), event.eventId(), event.taskId());
            throw new InvalidTaskReminderEventException("Unsupported eventVersion: " + event.eventVersion());
        }
    }
}
