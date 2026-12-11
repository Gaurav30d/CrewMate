package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Minimal client DTO mirroring Content Service's {@code LibraryItemResponse}.
 */
public record LibrarySourceItemDto(
        UUID id,
        UUID userId,
        String title,
        String contentType,
        String content,
        Instant createdAt,
        Instant updatedAt
) {
}
