package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.List;

/**
 * Creator-confirmed profile attributes retrieved within {@link BrandBrainContextDto}.
 */
public record CreatorProfileContextDto(
        String bio,
        String niche,
        String language,
        String targetAudience,
        List<String> contentPillars,
        String brandVoice,
        String brandPreferences,
        Instant updatedAt
) {
}
