package com.crewmate.aigen.service;

import com.crewmate.aigen.dto.MonthlyChannelAnalyticsComparisonDto;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;
import com.crewmate.aigen.dto.PerformanceTrend;
import com.crewmate.aigen.dto.YouTubeChannelAnalyticsDto;
import com.crewmate.aigen.dto.YouTubeDailyMetricDto;
import com.crewmate.aigen.dto.YouTubeMetricSummaryDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PerformanceComparisonAnalyzerTest {

    @Test
    void calculatesPositiveNegativeZeroAndNegativePreviousMetricComparisons() {
        PerformanceComparisonAnalyzer.MetricComparison positive =
                PerformanceComparisonAnalyzer.compareMetric("views", 18500, 12000);
        assertThat(positive.currentValue()).isEqualTo(18500L);
        assertThat(positive.previousValue()).isEqualTo(12000L);
        assertThat(positive.absoluteDifference()).isEqualTo(6500L);
        assertThat(positive.percentageDifference()).isCloseTo(54.166, within(0.01));
        assertThat(positive.formattedPercentage()).isEqualTo("+54.17%");

        PerformanceComparisonAnalyzer.MetricComparison negativeDelta =
                PerformanceComparisonAnalyzer.compareMetric("likes", 600, 800);
        assertThat(negativeDelta.absoluteDifference()).isEqualTo(-200L);
        assertThat(negativeDelta.percentageDifference()).isCloseTo(-25.0, within(0.01));
        assertThat(negativeDelta.formattedPercentage()).isEqualTo("-25.00%");

        PerformanceComparisonAnalyzer.MetricComparison zeroPrev =
                PerformanceComparisonAnalyzer.compareMetric("shares", 15, 0);
        assertThat(zeroPrev.absoluteDifference()).isEqualTo(15L);
        assertThat(zeroPrev.percentageDifference()).isNull();
        assertThat(zeroPrev.formattedPercentage()).contains("N/A");

        PerformanceComparisonAnalyzer.MetricComparison negativePrev =
                PerformanceComparisonAnalyzer.compareMetric("subscribersLost", -2, -5);
        assertThat(negativePrev.currentValue()).isEqualTo(-2L);
        assertThat(negativePrev.previousValue()).isEqualTo(-5L);
        assertThat(negativePrev.absoluteDifference()).isEqualTo(3L);
        assertThat(negativePrev.percentageDifference()).isNull();
        assertThat(negativePrev.formattedPercentage()).contains("N/A");
    }

    @Test
    void classifiesImprovedDeclinedStableAndMixedTrendsDeterministically() {
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = sampleWindow();

        // IMPROVED: both views and watch time > +2%
        var improved = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(18500, 29400, 95, 1240, 88, 42, 170, -3),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)),
                emptyVideos(window)
        );
        assertThat(improved.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.SUFFICIENT_FOR_COMPARISON);
        assertThat(improved.expectedTrend()).isEqualTo(PerformanceTrend.IMPROVED);

        // DECLINED: both views and watch time < -2%
        var declined = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(8000, 12000, 88, 500, 30, 10, 50, 12),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)),
                emptyVideos(window)
        );
        assertThat(declined.expectedTrend()).isEqualTo(PerformanceTrend.DECLINED);

        // STABLE: both within ±2.0%
        var stable = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(12120, 19300, 92, 825, 55, 21, 110, 9),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)),
                emptyVideos(window)
        );
        assertThat(stable.expectedTrend()).isEqualTo(PerformanceTrend.STABLE);

        // MIXED: views increased +25%, watch time decreased -28.21%
        var mixedOpposing = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(15000, 14000, 56, 820, 55, 21, 110, 9),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)),
                emptyVideos(window)
        );
        assertThat(mixedOpposing.expectedTrend()).isEqualTo(PerformanceTrend.MIXED);

        // MIXED: views increased +25% while watch time stayed flat (0%)
        var mixedDivergent = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(15000, 19500, 78, 820, 55, 21, 110, 9),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)),
                emptyVideos(window)
        );
        assertThat(mixedDivergent.expectedTrend()).isEqualTo(PerformanceTrend.MIXED);
    }

    @Test
    void detectsNoActivityAcrossZeroDailyRowsAndNullOrZeroVideoAnalytics() {
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = sampleWindow();
        YouTubeMetricSummaryDto zero = YouTubeMetricSummaryDto.empty();

        YouTubeDailyMetricDto zeroDay = new YouTubeDailyMetricDto(
                window.currentStartDate(), 0, 0, 0, 0, 0, 0, 0, 0
        );
        YouTubeChannelAnalyticsDto current = new YouTubeChannelAnalyticsDto(
                accountId, "UC", "Zero Channel", window.currentStartDate(), window.currentEndDate(),
                zero, Arrays.asList(zeroDay, null)
        );
        YouTubeChannelAnalyticsDto previous = new YouTubeChannelAnalyticsDto(
                accountId, "UC", "Zero Channel", window.previousStartDate(), window.previousEndDate(),
                zero, Arrays.asList(zeroDay, null)
        );
        YouTubeVideoAnalyticsPageDto zeroVideos = new YouTubeVideoAnalyticsPageDto(
                Arrays.asList(
                        null,
                        new YouTubeVideoAnalyticsItemDto("vid_null", "No Metrics", null, null, Instant.now(), 30L, "public", null),
                        new YouTubeVideoAnalyticsItemDto("vid_zero", "Zero Metrics", null, null, Instant.now(), 30L, "public", zero)
                ),
                null, null, 2, window.currentStartDate(), window.currentEndDate()
        );

        var result = PerformanceComparisonAnalyzer.analyze(
                new MonthlyChannelAnalyticsComparisonDto(window, current, previous),
                zeroVideos
        );

        assertThat(result.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.NO_ACTIVITY);
        assertThat(result.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
        assertThat(result.hasSampledVideos()).isTrue();
        assertThat(result.sampledVideoCount()).isEqualTo(2);
    }

    @Test
    void detectsInsufficientComparisonBaselineForSingleMetricZeroPreviousOrNegativePrimaryBaseline() {
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = sampleWindow();

        // Activity in only one secondary metric (likes=5) with zero views/watch time
        var singleMetricOnly = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(0, 0, 0, 5, 0, 0, 0, 0),
                        new YouTubeMetricSummaryDto(0, 0, 0, 2, 0, 0, 0, 0)),
                emptyVideos(window)
        );
        assertThat(singleMetricOnly.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE);
        assertThat(singleMetricOnly.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);

        // Zero previous views/watch time (new channel in current month)
        var zeroPrevious = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(1500, 2100, 84, 50, 5, 2, 12, 0),
                        YouTubeMetricSummaryDto.empty()),
                emptyVideos(window)
        );
        assertThat(zeroPrevious.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE);
        assertThat(zeroPrevious.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
        assertThat(zeroPrevious.metricComparisons().get(0).percentageDifference()).isNull();
        assertThat(zeroPrevious.metricComparisons().get(0).formattedPercentage()).contains("N/A");
        assertThat(zeroPrevious.metricComparisons().get(1).percentageDifference()).isNull();
        assertThat(zeroPrevious.metricComparisons().get(1).formattedPercentage()).contains("N/A");

        // Negative net metric counts as real activity (not NO_ACTIVITY) when baseline missing
        var negativeOnly = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(0, 0, 0, 0, 0, 0, 0, -2),
                        YouTubeMetricSummaryDto.empty()),
                emptyVideos(window)
        );
        assertThat(negativeOnly.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE);
        assertThat(negativeOnly.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
    }

    @Test
    void classifiesCurrentZeroMetricsAsDeclinedOrMixedWhenPreviousBaselineIsPositive() {
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = sampleWindow();
        YouTubeMetricSummaryDto previousPositive =
                new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9);

        // Previous positive -> current both zero = DECLINED (100% drop across both primary metrics)
        var currentBothZero = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window, YouTubeMetricSummaryDto.empty(), previousPositive),
                emptyVideos(window)
        );
        assertThat(currentBothZero.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.SUFFICIENT_FOR_COMPARISON);
        assertThat(currentBothZero.expectedTrend()).isEqualTo(PerformanceTrend.DECLINED);
        assertThat(currentBothZero.metricComparisons().get(0).absoluteDifference()).isEqualTo(-12000L);
        assertThat(currentBothZero.metricComparisons().get(0).formattedPercentage()).isEqualTo("-100.00%");
        assertThat(currentBothZero.metricComparisons().get(1).absoluteDifference()).isEqualTo(-19500L);
        assertThat(currentBothZero.metricComparisons().get(1).formattedPercentage()).isEqualTo("-100.00%");

        // Previous positive -> current one zero and one declining = DECLINED
        var currentOneZeroOneDeclining = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(0, 5000, 0, 0, 0, 0, 0, 0),
                        previousPositive),
                emptyVideos(window)
        );
        assertThat(currentOneZeroOneDeclining.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.SUFFICIENT_FOR_COMPARISON);
        assertThat(currentOneZeroOneDeclining.expectedTrend()).isEqualTo(PerformanceTrend.DECLINED);

        // Previous positive -> current one zero and one increasing = MIXED
        var currentOneZeroOneIncreasing = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window,
                        new YouTubeMetricSummaryDto(0, 25000, 0, 0, 0, 0, 0, 0),
                        previousPositive),
                emptyVideos(window)
        );
        assertThat(currentOneZeroOneIncreasing.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.SUFFICIENT_FOR_COMPARISON);
        assertThat(currentOneZeroOneIncreasing.expectedTrend()).isEqualTo(PerformanceTrend.MIXED);

        // Both periods zero = INSUFFICIENT_DATA (NO_ACTIVITY)
        var bothZero = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window, YouTubeMetricSummaryDto.empty(), YouTubeMetricSummaryDto.empty()),
                emptyVideos(window)
        );
        assertThat(bothZero.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.NO_ACTIVITY);
        assertThat(bothZero.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
    }

    @Test
    void preventsMissingSummariesFromBecomingFakeZeroBaselinesOrFalseDeclines() {
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = sampleWindow();
        YouTubeMetricSummaryDto positive =
                new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9);

        // Missing current summary with positive previous must NOT silently become 0 -> DECLINED
        var missingCurrentSummary = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window, null, positive),
                emptyVideos(window)
        );
        assertThat(missingCurrentSummary.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE);
        assertThat(missingCurrentSummary.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
        assertThat(missingCurrentSummary.metricComparisons()).isEmpty();

        // Missing previous summary with positive current -> INSUFFICIENT_DATA
        var missingPreviousSummary = PerformanceComparisonAnalyzer.analyze(
                comparison(accountId, window, positive, null),
                emptyVideos(window)
        );
        assertThat(missingPreviousSummary.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.INSUFFICIENT_COMPARISON_BASELINE);
        assertThat(missingPreviousSummary.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
        assertThat(missingPreviousSummary.metricComparisons()).isEmpty();

        // Null comparison and null summaries with null daily/video lists -> NO_ACTIVITY / INSUFFICIENT_DATA
        var nullComparison = PerformanceComparisonAnalyzer.analyze(null, null);
        assertThat(nullComparison.availabilityStatus())
                .isEqualTo(PerformanceComparisonAnalyzer.AnalyticsAvailabilityStatus.NO_ACTIVITY);
        assertThat(nullComparison.expectedTrend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
        assertThat(nullComparison.metricComparisons()).isEmpty();
    }

    private MonthlyComparisonWindow sampleWindow() {
        return new MonthlyComparisonWindow(
                YearMonth.of(2026, 12),
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 12),
                12,
                YearMonth.of(2026, 11),
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 12),
                12,
                true
        );
    }

    private MonthlyChannelAnalyticsComparisonDto comparison(
            UUID accountId,
            MonthlyComparisonWindow window,
            YouTubeMetricSummaryDto currentSummary,
            YouTubeMetricSummaryDto previousSummary
    ) {
        return new MonthlyChannelAnalyticsComparisonDto(
                window,
                new YouTubeChannelAnalyticsDto(accountId, "UC", "Test", window.currentStartDate(), window.currentEndDate(), currentSummary, List.of()),
                new YouTubeChannelAnalyticsDto(accountId, "UC", "Test", window.previousStartDate(), window.previousEndDate(), previousSummary, List.of())
        );
    }

    private YouTubeVideoAnalyticsPageDto emptyVideos(MonthlyComparisonWindow window) {
        return new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, window.currentStartDate(), window.currentEndDate()
        );
    }
}
