package com.crewmate.social.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Safe API response containing YouTube channel metadata, date bounds, aggregate summary,
 * and chronological daily performance metrics.
 */
public record ChannelAnalyticsResponse(
        UUID accountId,
        String channelId,
        String channelName,
        LocalDate startDate,
        LocalDate endDate,
        ChannelAnalyticsSummary summary,
        List<DailyMetricPoint> dailyMetrics
) {
}
