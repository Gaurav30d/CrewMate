package com.crewmate.aigen.dto;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * Structured AI Performance Coach analysis response for a connected YouTube account.
 */
public record PerformanceCoachResponse(
        UUID accountId,
        String channelName,
        YearMonth selectedMonth,
        AnalyticsPeriod currentPeriod,
        AnalyticsPeriod previousPeriod,
        PerformanceAssessment performanceAssessment,
        List<PerformanceStrength> strengths,
        List<ImprovementOpportunity> improvementOpportunities,
        List<CoachRecommendation> recommendations,
        List<NextVideoIdea> nextVideoIdeas,
        List<String> analysisLimitations
) {
}
