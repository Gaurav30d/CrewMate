package com.crewmate.aigen.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

/**
 * Single calendar-day YouTube analytics datapoint retrieved from Social Integration Service.
 */
public record YouTubeDailyMetricDto(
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
    /**
     * Rejects missing or {@code null} daily metric fields so partial payloads cannot silently
     * turn into {@code 0L} datapoints. Explicit {@code 0} values remain valid.
     */
    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static YouTubeDailyMetricDto fromJson(
            @JsonProperty("date") LocalDate date,
            @JsonProperty("views") Long views,
            @JsonProperty("estimatedMinutesWatched") Long estimatedMinutesWatched,
            @JsonProperty("averageViewDurationSeconds") Long averageViewDurationSeconds,
            @JsonProperty("likes") Long likes,
            @JsonProperty("comments") Long comments,
            @JsonProperty("shares") Long shares,
            @JsonProperty("subscribersGained") Long subscribersGained,
            @JsonProperty("subscribersLost") Long subscribersLost
    ) {
        if (date == null
                || views == null
                || estimatedMinutesWatched == null
                || averageViewDurationSeconds == null
                || likes == null
                || comments == null
                || shares == null
                || subscribersGained == null
                || subscribersLost == null) {
            throw new IllegalArgumentException("YouTube daily metric fields must not be missing or null");
        }
        return new YouTubeDailyMetricDto(
                date,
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
}
