package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Persisted Brand Brain snapshot response returned by User & Brand Service.
 */
public record PersistedBrandBrainDto(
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
        List<BrandBrainAttributeDto> pendingAttributes,
        List<BrandBrainAttributeDto> activeAttributes,
        List<BrandBrainAttributeDto> rejectedAttributes,
        List<AnalyzedVideoDto> analyzedVideos
) {
    /**
     * Persisted analyzed video entry returned in {@link PersistedBrandBrainDto}.
     */
    public record AnalyzedVideoDto(
            UUID id,
            String externalVideoId,
            String videoTitle,
            Instant publishedAt,
            String contentHash,
            Instant analyzedAt
    ) {
    }
}
