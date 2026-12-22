package com.crewmate.userbrand.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Response representation of an analyzed external video recorded in a Brand Brain.
 */
public record BrandBrainAnalyzedVideoResponse(
        UUID id,
        String externalVideoId,
        String videoTitle,
        Instant publishedAt,
        String contentHash,
        Instant analyzedAt
) {
}
