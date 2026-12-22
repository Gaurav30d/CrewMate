package com.crewmate.userbrand.dto;

import com.crewmate.userbrand.entity.BrandBrainAttributeType;
import com.crewmate.userbrand.entity.BrandBrainConfidence;
import com.crewmate.userbrand.entity.BrandBrainReviewStatus;
import com.crewmate.userbrand.entity.BrandBrainSource;

import java.time.Instant;
import java.util.UUID;

/**
 * Response representation of a persisted Brand Brain attribute.
 */
public record BrandBrainAttributeResponse(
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
