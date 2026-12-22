package com.crewmate.aigen.dto;

import java.util.UUID;

/**
 * Client-facing view of a persisted Brand Brain finding (pending or active/edited).
 */
public record BrandBrainFindingDto(
        UUID id,
        BrandBrainAttributeType type,
        String label,
        String description,
        BrandBrainConfidence confidence,
        boolean hypothesis,
        String evidenceSummary,
        BrandBrainSource source,
        BrandBrainReviewStatus reviewStatus
) {
}
