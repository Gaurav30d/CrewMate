package com.crewmate.userbrand.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Complete creator view of their persisted Brand Brain, grouped by review status.
 */
public record BrandBrainResponse(
        boolean exists,
        UUID id,
        UUID userId,
        UUID linkedSocialAccountId,
        String channelName,
        String sourceFingerprint,
        String analysisSummary,
        Instant lastAnalyzedAt,
        Instant createdAt,
        Instant updatedAt,
        List<BrandBrainAttributeResponse> pendingAttributes,
        List<BrandBrainAttributeResponse> activeAttributes,
        List<BrandBrainAttributeResponse> rejectedAttributes,
        List<BrandBrainAnalyzedVideoResponse> analyzedVideos
) {
}
