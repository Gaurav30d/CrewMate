package com.crewmate.content.dto;

import com.crewmate.content.entity.CalendarStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for updating the workflow status of a calendar entry.
 */
public record UpdateCalendarStatusRequest(
        @NotNull(message = "Status is required")
        CalendarStatus status
) {
}
