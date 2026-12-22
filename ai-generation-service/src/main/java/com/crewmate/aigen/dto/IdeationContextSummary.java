package com.crewmate.aigen.dto;

/**
 * Transparency summary indicating which creator context sources informed an ideation run.
 */
public record IdeationContextSummary(
        boolean hasCreatorProfile,
        int activeBrandBrainAttributesCount,
        int rejectedExclusionsCount,
        int recentVideosCount,
        int existingIdeasCount,
        boolean usedInstructions,
        boolean usedLiveYouTubeAccount
) {
}
