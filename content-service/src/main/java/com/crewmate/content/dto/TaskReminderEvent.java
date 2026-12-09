package com.crewmate.content.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Versioned Kafka event contract published when a production task reminder is due.
 */
public record TaskReminderEvent(
        UUID eventId,
        UUID taskId,
        UUID userId,
        String taskTitle,
        Instant dueAt,
        Instant reminderAt,
        Instant occurredAt,
        String eventType,
        Integer eventVersion
) {

    public static final String EVENT_TYPE_TASK_REMINDER_DUE = "TaskReminderDue";
    public static final int CURRENT_EVENT_VERSION = 1;

    public static TaskReminderEvent taskReminderDue(
            UUID taskId,
            UUID userId,
            String taskTitle,
            Instant dueAt,
            Instant reminderAt
    ) {
        return new TaskReminderEvent(
                UUID.randomUUID(),
                taskId,
                userId,
                taskTitle,
                dueAt,
                reminderAt,
                Instant.now(),
                EVENT_TYPE_TASK_REMINDER_DUE,
                CURRENT_EVENT_VERSION
        );
    }
}
