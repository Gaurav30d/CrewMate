package com.crewmate.notification.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Versioned Kafka event contract consumed when a production task reminder becomes due.
 */
public record TaskReminderEvent(
        @NotNull(message = "eventId is required")
        UUID eventId,

        @NotNull(message = "taskId is required")
        UUID taskId,

        @NotNull(message = "userId is required")
        UUID userId,

        @NotBlank(message = "taskTitle must not be blank")
        @Size(max = 200, message = "taskTitle must not exceed 200 characters")
        String taskTitle,

        Instant dueAt,

        Instant reminderAt,

        @NotNull(message = "occurredAt is required")
        Instant occurredAt,

        @NotBlank(message = "eventType must not be blank")
        String eventType,

        @NotNull(message = "eventVersion is required")
        @Min(value = 1, message = "eventVersion must be positive")
        Integer eventVersion
) {

    public static final String EVENT_TYPE_TASK_REMINDER_DUE = "TaskReminderDue";
    public static final int SUPPORTED_EVENT_VERSION = 1;
}
