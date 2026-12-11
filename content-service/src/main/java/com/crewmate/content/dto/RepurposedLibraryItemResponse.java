package com.crewmate.content.dto;

import com.crewmate.content.entity.ContentType;
import com.crewmate.content.entity.RepurposedPlatform;
import com.crewmate.content.entity.RepurposedSourceType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response payload representing a saved repurposed draft with full structured fields and readable summary.
 */
public record RepurposedLibraryItemResponse(
        UUID id,
        UUID userId,
        ContentType contentType,
        RepurposedPlatform platform,
        UUID sourceLibraryItemId,
        RepurposedSourceType sourceType,
        String title,
        String hook,
        List<RepurposedScriptSectionDto> sections,
        String body,
        String caption,
        String callToAction,
        List<String> hashtags,
        Integer estimatedDurationSeconds,
        String content,
        Instant createdAt,
        Instant updatedAt
) {
}
