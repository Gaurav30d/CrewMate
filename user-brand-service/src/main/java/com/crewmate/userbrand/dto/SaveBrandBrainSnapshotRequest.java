package com.crewmate.userbrand.dto;

import com.crewmate.userbrand.entity.BrandBrainAttributeType;
import com.crewmate.userbrand.entity.BrandBrainConfidence;
import com.crewmate.userbrand.entity.BrandBrainSource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Internal snapshot payload persisted after YouTube content analysis.
 */
public record SaveBrandBrainSnapshotRequest(
        UUID linkedSocialAccountId,

        @Size(max = 255, message = "channelName must not exceed 255 characters")
        String channelName,

        @NotBlank(message = "sourceFingerprint is required")
        @Pattern(regexp = "^[a-fA-F0-9]{64}$", message = "sourceFingerprint must be a 64-character SHA-256 hex digest")
        String sourceFingerprint,

        @NotBlank(message = "analysisSummary is required")
        @Size(max = 2000, message = "analysisSummary must not exceed 2000 characters")
        String analysisSummary,

        @NotNull(message = "lastAnalyzedAt is required")
        Instant lastAnalyzedAt,

        @NotNull(message = "attributes list is required")
        @Valid
        List<SnapshotAttributeItem> attributes,

        @NotNull(message = "analyzedVideos list is required")
        @Valid
        List<SnapshotAnalyzedVideoItem> analyzedVideos
) {
    public record SnapshotAttributeItem(
            @NotNull(message = "attributeType is required")
            BrandBrainAttributeType attributeType,

            @NotBlank(message = "label is required")
            @Size(max = 200, message = "label must not exceed 200 characters")
            String label,

            @Size(max = 1000, message = "description must not exceed 1000 characters")
            String description,

            @NotNull(message = "confidence is required")
            BrandBrainConfidence confidence,

            boolean hypothesis,

            @Size(max = 500, message = "evidenceSummary must not exceed 500 characters")
            String evidenceSummary,

            BrandBrainSource source
    ) {
    }

    public record SnapshotAnalyzedVideoItem(
            @NotBlank(message = "externalVideoId is required")
            @Size(max = 128, message = "externalVideoId must not exceed 128 characters")
            String externalVideoId,

            @NotBlank(message = "videoTitle is required")
            @Size(max = 300, message = "videoTitle must not exceed 300 characters")
            String videoTitle,

            Instant publishedAt,

            @NotBlank(message = "contentHash is required")
            @Pattern(regexp = "^[a-fA-F0-9]{64}$", message = "contentHash must be a 64-character SHA-256 hex digest")
            String contentHash,

            Instant analyzedAt
    ) {
    }
}
