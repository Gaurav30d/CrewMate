package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Idea Vault entry deserialized from Content Service ({@code GET /api/ideas}).
 */
public record IdeaVaultItemDto(
        UUID id,
        String title,
        String description,
        String category,
        String status,
        Instant createdAt,
        Instant updatedAt
) {
}
