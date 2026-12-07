package com.crewmate.content.dto;

import com.crewmate.content.entity.TaskPriority;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.entity.TaskType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Request payload for creating or updating a production task.
 */
public record ProductionTaskRequest(
        @NotBlank(message = "Title must not be blank")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,

        @NotNull(message = "Task type is required")
        TaskType taskType,

        @NotNull(message = "Priority is required")
        TaskPriority priority,

        TaskStatus status,

        UUID calendarEntryId,

        Instant dueAt,

        Instant reminderAt
) {
    public ProductionTaskRequest {
        title = title != null ? title.trim() : null;
        description = normalizeOptional(description);
    }

    @AssertTrue(message = "Reminder date must not occur after due date")
    public boolean isReminderWithinDueDate() {
        if (reminderAt != null && dueAt != null) {
            return !reminderAt.isAfter(dueAt);
        }
        return true;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
