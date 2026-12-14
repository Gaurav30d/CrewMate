package com.crewmate.social.dto;

import java.time.Instant;

/**
 * Safe YouTube video metadata payload returned as part of detailed video analytics.
 */
public record VideoMetadataResponse(
        String videoId,
        String title,
        String description,
        String thumbnailUrl,
        Instant publishedAt,
        Long durationSeconds,
        String privacyStatus
) {
}
