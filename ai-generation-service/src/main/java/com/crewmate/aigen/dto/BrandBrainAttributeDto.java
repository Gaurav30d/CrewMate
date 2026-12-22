package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Persisted Brand Brain attribute retrieved from User & Brand Service.
 */
public record BrandBrainAttributeDto(
        UUID id,
        BrandBrainAttributeType attributeType,
        String label,
        String description,
        BrandBrainConfidence confidence,
        boolean hypothesis,
        String evidenceSummary,
        BrandBrainSource source,
        BrandBrainReviewStatus reviewStatus,
        String sourceFingerprint,
        Instant createdAt,
        Instant updatedAt
) {
}
