package com.crewmate.social.dto;

import java.time.Instant;

/**
 * Combined YouTube video metadata and reporting-window analytics metrics for a single uploaded video.
 */
public record VideoAnalyticsItem(
        String videoId,
        String title,
        String description,
        String thumbnailUrl,
        Instant publishedAt,
        Long durationSeconds,
        String privacyStatus,
        VideoAnalyticsMetrics analytics
) {
}
