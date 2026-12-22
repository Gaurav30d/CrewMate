package com.crewmate.userbrand.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Effective Brand Brain context consumed by downstream generation flows,
 * combining creator-confirmed {@code CreatorProfile} fields with active
 * (ACCEPTED / EDITED) Brand Brain attributes and REJECTED exclusions.
 */
public record BrandBrainContextResponse(
        UUID userId,
        CreatorProfileContext creatorProfile,
        boolean hasBrandBrain,
        UUID brandBrainId,
        UUID linkedSocialAccountId,
        String channelName,
        String sourceFingerprint,
        String analysisSummary,
        Instant lastAnalyzedAt,
        List<BrandBrainAttributeResponse> activeAttributes,
        List<BrandBrainAttributeResponse> excludedAttributes,
        List<String> analyzedVideoIds
) {
    /**
     * Creator-confirmed profile attributes sourced directly from {@code CreatorProfile}.
     */
    public record CreatorProfileContext(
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
}
