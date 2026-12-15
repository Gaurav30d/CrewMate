package com.crewmate.aigen.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * YouTube performance metrics summary mirroring the numeric contract returned by
 * Social Integration Service analytics endpoints. Negative values returned by YouTube
 * are preserved without clamping.
 */
public record YouTubeMetricSummaryDto(
        long views,
        long estimatedMinutesWatched,
        long averageViewDurationSeconds,
        long likes,
        long comments,
        long shares,
        long subscribersGained,
        long subscribersLost
) {
    /**
     * Rejects missing or {@code null} JSON metric fields so incomplete upstream payloads cannot
     * silently default to {@code 0L}. Explicit {@code 0} values remain valid.
     */
    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static YouTubeMetricSummaryDto fromJson(
            @JsonProperty("views") Long views,
            @JsonProperty("estimatedMinutesWatched") Long estimatedMinutesWatched,
            @JsonProperty("averageViewDurationSeconds") Long averageViewDurationSeconds,
            @JsonProperty("likes") Long likes,
            @JsonProperty("comments") Long comments,
            @JsonProperty("shares") Long shares,
            @JsonProperty("subscribersGained") Long subscribersGained,
            @JsonProperty("subscribersLost") Long subscribersLost
    ) {
        if (views == null
                || estimatedMinutesWatched == null
                || averageViewDurationSeconds == null
                || likes == null
                || comments == null
                || shares == null
                || subscribersGained == null
                || subscribersLost == null) {
            throw new IllegalArgumentException("YouTube metric summary fields must not be missing or null");
        }
        return new YouTubeMetricSummaryDto(
                views,
                estimatedMinutesWatched,
                averageViewDurationSeconds,
                likes,
                comments,
                shares,
                subscribersGained,
                subscribersLost
        );
    }

    public static YouTubeMetricSummaryDto empty() {
        return new YouTubeMetricSummaryDto(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
    }
}
