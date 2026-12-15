package com.crewmate.aigen.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Channel-level analytics response deserialized from Social Integration Service
 * ({@code GET /api/integrations/accounts/{accountId}/analytics/channel}).
 */
public record YouTubeChannelAnalyticsDto(
        UUID accountId,
        String channelId,
        String channelName,
        LocalDate startDate,
        LocalDate endDate,
        YouTubeMetricSummaryDto summary,
        List<YouTubeDailyMetricDto> dailyMetrics
) {
}
