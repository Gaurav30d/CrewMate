package com.crewmate.content.dto;

import com.crewmate.content.entity.ContentType;

import java.time.Instant;
import java.util.UUID;

/**
 * Response payload representing a saved Content Library item.
 */
public record LibraryItemResponse(
        UUID id,
        UUID userId,
        String title,
        ContentType contentType,
        String content,
        Instant createdAt,
        Instant updatedAt
) {
}
