package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Internal snapshot payload sent to User & Brand Service
 * ({@code PUT /api/internal/brand-brain/users/{userId}/snapshot}).
 */
public record SaveBrandBrainSnapshotDto(
        UUID linkedSocialAccountId,
        String channelName,
        String sourceFingerprint,
        String analysisSummary,
        Instant lastAnalyzedAt,
        List<SnapshotAttributeDto> attributes,
        List<SnapshotAnalyzedVideoDto> analyzedVideos
) {
}
