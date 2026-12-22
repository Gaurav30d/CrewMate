package com.crewmate.aigen.dto;

import java.util.List;
import java.util.Objects;

/**
 * Single personalized content idea candidate returned to the creator for review before saving.
 */
public record GeneratedIdeaItem(
        String title,
        String coreConcept,
        String description,
        String contentCategory,
        String contentPillar,
        String targetAudience,
        String openingHookAngle,
        String suggestedFormat,
        String fitRationale,
        List<String> relatedBrandBrainAttributes,
        BrandBrainConfidence confidence
) {
    public GeneratedIdeaItem {
        relatedBrandBrainAttributes = relatedBrandBrainAttributes == null
                ? List.of()
                : relatedBrandBrainAttributes.stream().filter(Objects::nonNull).toList();
    }
}
