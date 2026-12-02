package com.crewmate.content.dto;

import com.crewmate.content.entity.CalendarStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Request payload for creating or updating a scheduled content calendar entry.
 */
public record CalendarEntryRequest(
        @NotBlank(message = "Title must not be blank")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,

        @NotNull(message = "Scheduled date and time is required")
        Instant scheduledAt,

        @Size(max = 100, message = "Platform must not exceed 100 characters")
        String platform,

        CalendarStatus status,

        UUID ideaId,

        UUID libraryItemId,

        @Size(max = 2000, message = "Notes must not exceed 2000 characters")
        String notes
) {
    public CalendarEntryRequest {
        title = title != null ? title.trim() : null;
        platform = normalizeOptional(platform);
        notes = normalizeOptional(notes);
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
