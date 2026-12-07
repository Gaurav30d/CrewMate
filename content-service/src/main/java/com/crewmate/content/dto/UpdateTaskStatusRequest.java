package com.crewmate.content.dto;

import com.crewmate.content.entity.TaskStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for updating the execution status of a production task.
 */
public record UpdateTaskStatusRequest(
        @NotNull(message = "Status is required")
        TaskStatus status
) {
}
