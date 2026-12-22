package com.crewmate.aigen.dto;

/**
 * Single inferred attribute entry included in {@link SaveBrandBrainSnapshotDto}.
 */
public record SnapshotAttributeDto(
        BrandBrainAttributeType attributeType,
        String label,
        String description,
        BrandBrainConfidence confidence,
        boolean hypothesis,
        String evidenceSummary,
        BrandBrainSource source
) {
}
