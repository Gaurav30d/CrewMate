package com.crewmate.social.dto;

/**
 * YouTube video-level performance metrics for a requested reporting window.
 * Subscription metrics reflect subscriptions attributed to the video's watch page.
 */
public record VideoAnalyticsMetrics(
        long views,
        long estimatedMinutesWatched,
        long averageViewDurationSeconds,
        long likes,
        long comments,
        long shares,
        long subscribersGained,
        long subscribersLost
) {
    public static VideoAnalyticsMetrics empty() {
        return new VideoAnalyticsMetrics(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
    }
}
