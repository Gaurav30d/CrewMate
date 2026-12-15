package com.crewmate.aigen.dto;

import java.util.List;

/**
 * Overall AI assessment of the creator's channel performance across the comparison periods.
 */
public record PerformanceAssessment(
        PerformanceTrend trend,
        String summary,
        List<String> keyEvidence
) {
}
