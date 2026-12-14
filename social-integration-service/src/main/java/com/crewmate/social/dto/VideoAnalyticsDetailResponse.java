package com.crewmate.social.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Detailed YouTube video analytics response containing video metadata, aggregate summary,
 * chronological daily metrics, and the resolved reporting date range.
 */
public record VideoAnalyticsDetailResponse(
        UUID accountId,
        String channelId,
        String channelName,
        LocalDate startDate,
        LocalDate endDate,
        VideoMetadataResponse video,
        VideoAnalyticsMetrics summary,
        List<DailyMetricPoint> dailyMetrics
) {
}
