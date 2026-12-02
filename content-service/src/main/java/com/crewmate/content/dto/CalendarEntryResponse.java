package com.crewmate.content.dto;

import com.crewmate.content.entity.CalendarStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Response payload representing a scheduled content calendar entry.
 */
public record CalendarEntryResponse(
        UUID id,
        UUID userId,
        String title,
        Instant scheduledAt,
        String platform,
        CalendarStatus status,
        UUID ideaId,
        UUID libraryItemId,
        String notes,
        Instant createdAt,
        Instant updatedAt
) {
}
