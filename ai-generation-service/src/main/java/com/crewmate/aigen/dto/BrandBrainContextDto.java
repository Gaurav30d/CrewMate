package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Effective Brand Brain context deserialized from User & Brand Service
 * ({@code GET /api/brand-brain/context}).
 */
public record BrandBrainContextDto(
        UUID userId,
        CreatorProfileContextDto creatorProfile,
        boolean hasBrandBrain,
        UUID brandBrainId,
        UUID linkedSocialAccountId,
        String channelName,
        String sourceFingerprint,
        String analysisSummary,
        Instant lastAnalyzedAt,
        List<BrandBrainAttributeDto> activeAttributes,
        List<BrandBrainAttributeDto> excludedAttributes,
        List<String> analyzedVideoIds
) {
}
