package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Structured response returned by YouTube Brand Brain analysis orchestration.
 */
public record AnalyzeBrandBrainResponse(
        boolean analysisPerformed,
        UUID brandBrainId,
        UUID accountId,
        String channelId,
        String channelName,
        int videosAnalyzedCount,
        int attributesGeneratedCount,
        String analysisSummary,
        String sourceFingerprint,
        Instant lastAnalyzedAt,
        Map<BrandBrainAttributeType, List<BrandBrainFindingDto>> findingsByType,
        List<String> limitations
) {
}
