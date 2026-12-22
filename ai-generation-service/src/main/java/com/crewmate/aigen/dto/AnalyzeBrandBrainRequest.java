package com.crewmate.aigen.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Request payload for analyzing a creator's connected YouTube channel to build or refresh their Brand Brain.
 */
public record AnalyzeBrandBrainRequest(
        @NotNull(message = "Account ID is required")
        UUID accountId,

        @Min(value = 1, message = "maxVideos must be between 1 and 20")
        @Max(value = 20, message = "maxVideos must be between 1 and 20")
        Integer maxVideos,

        Boolean includeUnlisted,

        Boolean forceRefresh
) {
    public static final int DEFAULT_MAX_VIDEOS = 20;
    public static final int MIN_VIDEOS = 1;
    public static final int MAX_VIDEOS = 20;

    public int resolvedMaxVideos() {
        return maxVideos != null ? maxVideos : DEFAULT_MAX_VIDEOS;
    }

    public boolean resolvedIncludeUnlisted() {
        return Boolean.TRUE.equals(includeUnlisted);
    }

    public boolean resolvedForceRefresh() {
        return Boolean.TRUE.equals(forceRefresh);
    }
}
