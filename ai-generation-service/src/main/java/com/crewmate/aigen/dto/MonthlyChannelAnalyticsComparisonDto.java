package com.crewmate.aigen.dto;

/**
 * Paired current-period and previous-period channel analytics retrieved from Social Integration Service.
 */
public record MonthlyChannelAnalyticsComparisonDto(
        MonthlyComparisonWindow window,
        YouTubeChannelAnalyticsDto currentPeriod,
        YouTubeChannelAnalyticsDto previousPeriod
) {
}
