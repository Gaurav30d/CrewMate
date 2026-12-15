package com.crewmate.aigen.dto;

/**
 * Specific, prioritized recommendation grounded in observed creator analytics.
 */
public record CoachRecommendation(
        String title,
        String description,
        String reason,
        RecommendationPriority priority,
        String supportingEvidence,
        String nextStep
) {
}
