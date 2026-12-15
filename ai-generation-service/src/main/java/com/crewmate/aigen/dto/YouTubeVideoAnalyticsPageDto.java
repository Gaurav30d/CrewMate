package com.crewmate.aigen.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Paginated uploaded-video analytics response deserialized from Social Integration Service
 * ({@code GET /api/integrations/accounts/{accountId}/analytics/videos}).
 */
public record YouTubeVideoAnalyticsPageDto(
        List<YouTubeVideoAnalyticsItemDto> items,
        String nextPageToken,
        String prevPageToken,
        int totalResults,
        LocalDate startDate,
        LocalDate endDate
) {
}
