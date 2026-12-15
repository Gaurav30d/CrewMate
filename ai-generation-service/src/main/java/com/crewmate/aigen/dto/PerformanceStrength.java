package com.crewmate.aigen.dto;

/**
 * Identified channel strength grounded in retrieved analytics evidence.
 */
public record PerformanceStrength(
        String title,
        String explanation,
        String supportingEvidence
) {
}
