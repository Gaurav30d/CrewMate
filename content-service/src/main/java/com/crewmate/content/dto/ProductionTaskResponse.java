package com.crewmate.content.dto;

import com.crewmate.content.entity.TaskPriority;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.entity.TaskType;

import java.time.Instant;
import java.util.UUID;

/**
 * Response payload representing a creator's production task.
 */
public record ProductionTaskResponse(
        UUID id,
        UUID userId,
        String title,
        String description,
        TaskType taskType,
        TaskPriority priority,
        TaskStatus status,
        UUID calendarEntryId,
        Instant dueAt,
        Instant reminderAt,
        Instant createdAt,
        Instant updatedAt
) {
}
