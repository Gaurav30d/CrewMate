package com.crewmate.social.dto;

import java.time.LocalDate;

/**
 * Single calendar-day YouTube channel performance data point.
 */
public record DailyMetricPoint(
        LocalDate date,
        long views,
        long estimatedMinutesWatched,
        long averageViewDurationSeconds,
        long likes,
        long comments,
        long shares,
        long subscribersGained,
        long subscribersLost
) {
}
