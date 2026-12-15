package com.crewmate.aigen.dto;

import java.time.Instant;

/**
 * Single uploaded video entry with metadata and analytics retrieved from Social Integration Service.
 * Represents a sampled slice of uploaded videos, not necessarily the channel's global top performers.
 */
public record YouTubeVideoAnalyticsItemDto(
        String videoId,
        String title,
        String description,
        String thumbnailUrl,
        Instant publishedAt,
        Long durationSeconds,
        String privacyStatus,
        YouTubeMetricSummaryDto analytics
) {
}
