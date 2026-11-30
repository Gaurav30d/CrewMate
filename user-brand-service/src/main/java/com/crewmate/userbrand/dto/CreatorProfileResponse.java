package com.crewmate.userbrand.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response payload representing a creator's brand profile.
 */
public record CreatorProfileResponse(
        UUID id,
        UUID userId,
        String bio,
        String niche,
        String language,
        String targetAudience,
        List<String> contentPillars,
        String brandVoice,
        String brandPreferences,
        Instant createdAt,
        Instant updatedAt
) {
}

