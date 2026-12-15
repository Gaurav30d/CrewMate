package com.crewmate.aigen.dto;

/**
 * Identified performance opportunity grounded in analytics evidence with a practical next action.
 */
public record ImprovementOpportunity(
        String title,
        String explanation,
        String supportingEvidence,
        String practicalAction
) {
}
