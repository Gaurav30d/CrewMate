package com.crewmate.social.dto;

/**
 * Aggregate YouTube channel performance metrics for a requested date range.
 */
public record ChannelAnalyticsSummary(
        long views,
        long estimatedMinutesWatched,
        long averageViewDurationSeconds,
        long likes,
        long comments,
        long shares,
        long subscribersGained,
        long subscribersLost
) {
    public static ChannelAnalyticsSummary empty() {
        return new ChannelAnalyticsSummary(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
    }
}
