package com.crewmate.aigen.service;

import com.crewmate.aigen.dto.MonthlyChannelAnalyticsComparisonDto;
import com.crewmate.aigen.dto.PerformanceTrend;
import com.crewmate.aigen.dto.YouTubeChannelAnalyticsDto;
import com.crewmate.aigen.dto.YouTubeDailyMetricDto;
import com.crewmate.aigen.dto.YouTubeMetricSummaryDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;

import java.util.List;
import java.util.Locale;

/**
 * Performs deterministic metric delta, safe percentage, analytics-availability, and overall
 * trend classification calculations in Java so Gemini cannot fabricate or contradict metric trends.
 *
 * <p>Server-side trend policy using primary indicators ({@code views} and {@code estimatedMinutesWatched}):
 * <ul>
 *   <li>{@link AnalyticsAvailabilityStatus#NO_ACTIVITY} or {@link AnalyticsAvailabilityStatus#INSUFFICIENT_COMPARISON_BASELINE}:
 *       classified as {@link PerformanceTrend#INSUFFICIENT_DATA}.</li>
 *   <li>Percentage deltas are computed ONLY when the previous period value is strictly positive ({@code > 0});
 *       otherwise percentage difference is {@code null} with an explicit unavailable marker.</li>
 *   <li>With a sufficient baseline ({@code previous.views() > 0 && previous.estimatedMinutesWatched() > 0}):
 *       <ul>
 *         <li>Both increase above {@code +2.0%}: {@link PerformanceTrend#IMPROVED}.</li>
 *         <li>Both decrease below {@code -2.0%}: {@link PerformanceTrend#DECLINED}.</li>
 *         <li>Both remain within {@code ±2.0%}: {@link PerformanceTrend#STABLE}.</li>
 *         <li>Opposing directions or one moving beyond {@code ±2.0%} while the other is flat:
 *             {@link PerformanceTrend#MIXED}.</li>
 *       </ul>
 *   </li>
 * </ul>
 */
public final class PerformanceComparisonAnalyzer {

    static final double STABLE_TOLERANCE_PERCENT = 2.0;
    private static final String PERCENTAGE_UNAVAILABLE = "N/A (previous value is zero or negative)";

    private PerformanceComparisonAnalyzer() {
    }

    public static DeterministicComparisonResult analyze(
            MonthlyChannelAnalyticsComparisonDto comparison,
            YouTubeVideoAnalyticsPageDto videoPage
    ) {
        YouTubeChannelAnalyticsDto current = comparison != null ? comparison.currentPeriod() : null;
        YouTubeChannelAnalyticsDto previous = comparison != null ? comparison.previousPeriod() : null;

        boolean hasCurrentSummary = current != null && current.summary() != null;
        boolean hasPreviousSummary = previous != null && previous.summary() != null;

        boolean currentSummaryActive = hasCurrentSummary && hasAnySummaryActivity(current.summary());
        boolean previousSummaryActive = hasPreviousSummary && hasAnySummaryActivity(previous.summary());
        boolean currentDailyActive = hasAnyDailyActivity(current != null ? current.dailyMetrics() : null);
        boolean previousDailyActive = hasAnyDailyActivity(previous != null ? previous.dailyMetrics() : null);
        boolean videoAnalyticsActive = hasAnyVideoActivity(videoPage != null ? videoPage.items() : null);

        boolean currentChannelActive = currentSummaryActive || currentDailyActive;
        boolean previousChannelActive = previousSummaryActive || previousDailyActive;
        boolean anyActivity = currentChannelActive || previousChannelActive || videoAnalyticsActive;

        List<MetricComparison> metricComparisons = (hasCurrentSummary && hasPreviousSummary)
                ? List.of(
                        compareMetric("views", current.summary().views(), previous.summary().views()),
                        compareMetric("estimatedMinutesWatched", current.summary().estimatedMinutesWatched(), previous.summary().estimatedMinutesWatched()),
                        compareMetric("averageViewDurationSeconds", current.summary().averageViewDurationSeconds(), previous.summary().averageViewDurationSeconds()),
                        compareMetric("likes", current.summary().likes(), previous.summary().likes()),
                        compareMetric("comments", current.summary().comments(), previous.summary().comments()),
                        compareMetric("shares", current.summary().shares(), previous.summary().shares()),
                        compareMetric("subscribersGained", current.summary().subscribersGained(), previous.summary().subscribersGained()),
                        compareMetric("subscribersLost", current.summary().subscribersLost(), previous.summary().subscribersLost())
                )
                : List.of();

        int sampledVideoCount = countNonNullVideos(videoPage != null ? videoPage.items() : null);
        boolean hasAnyVideoMetricsObject = countVideosWithAnalytics(videoPage != null ? videoPage.items() : null) > 0;

        AnalyticsAvailabilityStatus availabilityStatus = determineAvailabilityStatus(
                anyActivity,
                hasCurrentSummary,
                hasPreviousSummary,
                hasCurrentSummary ? current.summary() : null,
                hasPreviousSummary ? previous.summary() : null
        );

        TrendDecision decision = classifyTrend(
                availabilityStatus,
                !metricComparisons.isEmpty() ? metricComparisons.get(0) : null,
                metricComparisons.size() > 1 ? metricComparisons.get(1) : null
        );

        return new DeterministicComparisonResult(
                availabilityStatus,
                decision.trend(),
                decision.reason(),
                metricComparisons,
                sampledVideoCount > 0,
                sampledVideoCount,
                hasAnyVideoMetricsObject
        );
    }

    static MetricComparison compareMetric(String metricName, long currentValue, long previousValue) {
        long absoluteDifference = currentValue - previousValue;
        if (previousValue <= 0L) {
            return new MetricComparison(
                    metricName,
                    currentValue,
                    previousValue,
                    absoluteDifference,
                    null,
                    PERCENTAGE_UNAVAILABLE
            );
        }
        double percentage = ((double) absoluteDifference / (double) previousValue) * 100.0;
        String formatted = formatPercentage(percentage);
        return new MetricComparison(
                metricName,
                currentValue,
                previousValue,
                absoluteDifference,
                percentage,
                formatted
        );
    }

    private static AnalyticsAvailabilityStatus determineAvailabilityStatus(
            boolean anyActivity,
            boolean hasCurrentSummary,
            boolean hasPreviousSummary,
            YouTubeMetricSummaryDto currentSummary,
            YouTubeMetricSummaryDto previousSummary
    ) {
        if (!anyActivity) {
            return AnalyticsAvailabilityStatus.NO_ACTIVITY;
        }
        if (!hasCurrentSummary || !hasPreviousSummary) {
            return AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE;
        }
        if (previousSummary.views() <= 0L || previousSummary.estimatedMinutesWatched() <= 0L) {
            return AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE;
        }
        if (currentSummary.views() < 0L || currentSummary.estimatedMinutesWatched() < 0L) {
            return AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE;
        }
        return AnalyticsAvailabilityStatus.SUFFICIENT_FOR_COMPARISON;
    }

    private static TrendDecision classifyTrend(
            AnalyticsAvailabilityStatus availabilityStatus,
            MetricComparison viewsComparison,
            MetricComparison watchTimeComparison
    ) {
        if (availabilityStatus == AnalyticsAvailabilityStatus.NO_ACTIVITY) {
            return new TrendDecision(
                    PerformanceTrend.INSUFFICIENT_DATA,
                    "No non-zero channel, daily, or sampled video metrics were recorded in either period."
            );
        }
        if (availabilityStatus == AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE) {
            return new TrendDecision(
                    PerformanceTrend.INSUFFICIENT_DATA,
                    "Previous-period primary comparison baseline (views and watch time) is missing or non-positive."
            );
        }

        double viewsPct = viewsComparison.percentageDifference();
        double watchPct = watchTimeComparison.percentageDifference();
        Direction viewsDir = directionOf(viewsPct);
        Direction watchDir = directionOf(watchPct);

        if (viewsDir == Direction.UP && watchDir == Direction.UP) {
            return new TrendDecision(
                    PerformanceTrend.IMPROVED,
                    "Both primary indicators increased above +2.0% (views "
                            + viewsComparison.formattedPercentage()
                            + ", estimatedMinutesWatched "
                            + watchTimeComparison.formattedPercentage() + ")."
            );
        }
        if (viewsDir == Direction.DOWN && watchDir == Direction.DOWN) {
            return new TrendDecision(
                    PerformanceTrend.DECLINED,
                    "Both primary indicators decreased below -2.0% (views "
                            + viewsComparison.formattedPercentage()
                            + ", estimatedMinutesWatched "
                            + watchTimeComparison.formattedPercentage() + ")."
            );
        }
        if (viewsDir == Direction.FLAT && watchDir == Direction.FLAT) {
            return new TrendDecision(
                    PerformanceTrend.STABLE,
                    "Both primary indicators remained within ±2.0% (views "
                            + viewsComparison.formattedPercentage()
                            + ", estimatedMinutesWatched "
                            + watchTimeComparison.formattedPercentage() + ")."
            );
        }
        return new TrendDecision(
                PerformanceTrend.MIXED,
                "Primary indicators showed mixed or divergent movement (views "
                        + viewsComparison.formattedPercentage()
                        + ", estimatedMinutesWatched "
                        + watchTimeComparison.formattedPercentage() + ")."
        );
    }

    private static Direction directionOf(double percentageChange) {
        if (percentageChange > STABLE_TOLERANCE_PERCENT) {
            return Direction.UP;
        }
        if (percentageChange < -STABLE_TOLERANCE_PERCENT) {
            return Direction.DOWN;
        }
        return Direction.FLAT;
    }

    private static String formatPercentage(double percentage) {
        if (Math.abs(percentage) < 0.005) {
            return "0.00%";
        }
        return String.format(Locale.ROOT, "%+.2f%%", percentage);
    }

    static boolean hasAnySummaryActivity(YouTubeMetricSummaryDto summary) {
        return summary != null && (
                summary.views() != 0L
                        || summary.estimatedMinutesWatched() != 0L
                        || summary.averageViewDurationSeconds() != 0L
                        || summary.likes() != 0L
                        || summary.comments() != 0L
                        || summary.shares() != 0L
                        || summary.subscribersGained() != 0L
                        || summary.subscribersLost() != 0L
        );
    }

    static boolean hasAnyDailyActivity(List<YouTubeDailyMetricDto> dailyMetrics) {
        if (dailyMetrics == null || dailyMetrics.isEmpty()) {
            return false;
        }
        for (YouTubeDailyMetricDto day : dailyMetrics) {
            if (day != null && (
                    day.views() != 0L
                            || day.estimatedMinutesWatched() != 0L
                            || day.averageViewDurationSeconds() != 0L
                            || day.likes() != 0L
                            || day.comments() != 0L
                            || day.shares() != 0L
                            || day.subscribersGained() != 0L
                            || day.subscribersLost() != 0L
            )) {
                return true;
            }
        }
        return false;
    }

    static boolean hasAnyVideoActivity(List<YouTubeVideoAnalyticsItemDto> videos) {
        if (videos == null || videos.isEmpty()) {
            return false;
        }
        for (YouTubeVideoAnalyticsItemDto video : videos) {
            if (video != null && hasAnySummaryActivity(video.analytics())) {
                return true;
            }
        }
        return false;
    }

    private static int countNonNullVideos(List<YouTubeVideoAnalyticsItemDto> videos) {
        if (videos == null || videos.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (YouTubeVideoAnalyticsItemDto video : videos) {
            if (video != null) {
                count++;
            }
        }
        return count;
    }

    private static int countVideosWithAnalytics(List<YouTubeVideoAnalyticsItemDto> videos) {
        if (videos == null || videos.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (YouTubeVideoAnalyticsItemDto video : videos) {
            if (video != null && video.analytics() != null) {
                count++;
            }
        }
        return count;
    }

    private enum Direction {
        UP,
        DOWN,
        FLAT
    }

    private record TrendDecision(PerformanceTrend trend, String reason) {
    }

    public enum AnalyticsAvailabilityStatus {
        NO_ACTIVITY,
        INSUFFICIENT_COMPARISON_BASELINE,
        SUFFICIENT_FOR_COMPARISON
    }

    public record MetricComparison(
            String metricName,
            long currentValue,
            long previousValue,
            long absoluteDifference,
            Double percentageDifference,
            String formattedPercentage
    ) {
    }

    public record DeterministicComparisonResult(
            AnalyticsAvailabilityStatus availabilityStatus,
            PerformanceTrend expectedTrend,
            String trendReason,
            List<MetricComparison> metricComparisons,
            boolean hasSampledVideos,
            int sampledVideoCount,
            boolean hasVideoAnalytics
    ) {
    }
}
