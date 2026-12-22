package com.crewmate.aigen.dto;

import java.time.Instant;

/**
 * Metadata hash entry for a video included in {@link SaveBrandBrainSnapshotDto}.
 */
public record SnapshotAnalyzedVideoDto(
        String externalVideoId,
        String videoTitle,
        Instant publishedAt,
        String contentHash,
        Instant analyzedAt
) {
}
