package com.crewmate.content.dto;

import com.crewmate.content.entity.IdeaStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Response payload representing a content idea.
 */
public record IdeaResponse(
        UUID id,
        UUID userId,
        String title,
        String description,
        String category,
        IdeaStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
