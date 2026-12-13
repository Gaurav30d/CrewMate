package com.crewmate.social.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Cursor-paginated list of uploaded YouTube videos paired with reporting-window analytics.
 */
public record VideoAnalyticsPageResponse(
        List<VideoAnalyticsItem> items,
        String nextPageToken,
        String prevPageToken,
        int totalResults,
        LocalDate startDate,
        LocalDate endDate
) {
}
