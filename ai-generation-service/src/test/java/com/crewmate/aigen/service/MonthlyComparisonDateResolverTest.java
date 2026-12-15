package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.InvalidAnalyticsRequestException;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MonthlyComparisonDateResolverTest {

    @Test
    void resolvesCurrentPartialMonthUsingPacificTimezoneAndTwoDayLagWithEqualDayCount() {
        // 2026-12-14T06:00:00Z is 2026-12-13 22:00 PST (America/Los_Angeles) -> latest available = 2026-12-11
        Clock clock = Clock.fixed(Instant.parse("2026-12-14T06:00:00Z"), ZoneOffset.UTC);

        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(clock);

        assertThat(window.targetMonth()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(window.currentStartDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(window.currentEndDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(window.currentDays()).isEqualTo(11);
        assertThat(window.comparisonMonth()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(window.previousStartDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(window.previousEndDate()).isEqualTo(LocalDate.of(2026, 11, 11));
        assertThat(window.previousDays()).isEqualTo(11);
        assertThat(window.partialMonthToDate()).isTrue();

        // Null selectedMonth defaults identically to current reporting month
        assertThat(MonthlyComparisonDateResolver.resolveForMonth(clock, null)).isEqualTo(window);
    }

    @Test
    void resolvesPreviousCompleteMonthAndCompletedSelectedMonthIncludingSecondDayOfMonth() {
        Clock midMonthClock = Clock.fixed(Instant.parse("2026-12-14T18:00:00Z"), ZoneOffset.UTC);

        MonthlyComparisonWindow previousComplete = MonthlyComparisonDateResolver.resolvePreviousCompleteMonth(midMonthClock);
        assertThat(previousComplete.targetMonth()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(previousComplete.currentStartDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(previousComplete.currentEndDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(previousComplete.currentDays()).isEqualTo(30);
        assertThat(previousComplete.comparisonMonth()).isEqualTo(YearMonth.of(2026, 10));
        assertThat(previousComplete.previousStartDate()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(previousComplete.previousEndDate()).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(previousComplete.previousDays()).isEqualTo(31);
        assertThat(previousComplete.partialMonthToDate()).isFalse();

        // On Dec 2 PT, 2-day lag yields Nov 30, so Nov is already complete -> previousCompleteMonth must return Nov vs Oct
        Clock dec2Clock = Clock.fixed(Instant.parse("2026-12-02T18:00:00Z"), ZoneOffset.UTC);
        MonthlyComparisonWindow dec2Complete = MonthlyComparisonDateResolver.resolvePreviousCompleteMonth(dec2Clock);
        assertThat(dec2Complete.targetMonth()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(dec2Complete.comparisonMonth()).isEqualTo(YearMonth.of(2026, 10));
        assertThat(dec2Complete.partialMonthToDate()).isFalse();

        // User-selected completed month (Oct 2026 vs Sep 2026)
        MonthlyComparisonWindow selected = MonthlyComparisonDateResolver.resolveForMonth(
                midMonthClock,
                YearMonth.of(2026, 10)
        );
        assertThat(selected.targetMonth()).isEqualTo(YearMonth.of(2026, 10));
        assertThat(selected.comparisonMonth()).isEqualTo(YearMonth.of(2026, 9));
        assertThat(selected.partialMonthToDate()).isFalse();
    }

    @Test
    void handlesYearRolloverLeapYearFebruaryMarchCapAndDstBoundaries() {
        // January 2026 vs December 2025 year rollover (partial MTD)
        Clock jan15Clock = Clock.fixed(Instant.parse("2026-01-15T18:00:00Z"), ZoneOffset.UTC);
        MonthlyComparisonWindow janMtd = MonthlyComparisonDateResolver.resolveCurrentMonth(jan15Clock);
        assertThat(janMtd.targetMonth()).isEqualTo(YearMonth.of(2026, 1));
        assertThat(janMtd.comparisonMonth()).isEqualTo(YearMonth.of(2025, 12));
        assertThat(janMtd.currentStartDate()).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(janMtd.currentEndDate()).isEqualTo(LocalDate.of(2026, 1, 13));
        assertThat(janMtd.previousStartDate()).isEqualTo(LocalDate.of(2025, 12, 1));
        assertThat(janMtd.previousEndDate()).isEqualTo(LocalDate.of(2025, 12, 13));
        assertThat(janMtd.currentDays()).isEqualTo(janMtd.previousDays()).isEqualTo(13);

        // Leap-year February (2024-02 completed = 29 days vs 2024-01 = 31 days; partial March capped to 29 days)
        Clock leapApril1Clock = Clock.fixed(Instant.parse("2024-04-01T18:00:00Z"), ZoneOffset.UTC);
        MonthlyComparisonWindow leapFeb = MonthlyComparisonDateResolver.resolveForMonth(
                leapApril1Clock,
                YearMonth.of(2024, 2)
        );
        assertThat(leapFeb.currentStartDate()).isEqualTo(LocalDate.of(2024, 2, 1));
        assertThat(leapFeb.currentEndDate()).isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(leapFeb.currentDays()).isEqualTo(29);
        assertThat(leapFeb.previousDays()).isEqualTo(31);
        assertThat(leapFeb.partialMonthToDate()).isFalse();

        // Leap March 30 available vs 29-day Feb 2024: documented equal-duration cap limits both to 29 days
        MonthlyComparisonWindow leapMarchMtd = MonthlyComparisonDateResolver.resolveCurrentMonth(leapApril1Clock);
        assertThat(leapMarchMtd.currentStartDate()).isEqualTo(LocalDate.of(2024, 3, 1));
        assertThat(leapMarchMtd.currentEndDate()).isEqualTo(LocalDate.of(2024, 3, 29));
        assertThat(leapMarchMtd.previousStartDate()).isEqualTo(LocalDate.of(2024, 2, 1));
        assertThat(leapMarchMtd.previousEndDate()).isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(leapMarchMtd.currentDays()).isEqualTo(leapMarchMtd.previousDays()).isEqualTo(29);

        // Non-leap March 30 available vs 28-day Feb 2026: caps both ranges at 28 days for strict duration equivalence
        Clock nonLeapApril1Clock = Clock.fixed(Instant.parse("2026-04-01T18:00:00Z"), ZoneOffset.UTC);
        MonthlyComparisonWindow nonLeapMarchMtd = MonthlyComparisonDateResolver.resolveCurrentMonth(nonLeapApril1Clock);
        assertThat(nonLeapMarchMtd.currentEndDate()).isEqualTo(LocalDate.of(2026, 3, 28));
        assertThat(nonLeapMarchMtd.previousEndDate()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(nonLeapMarchMtd.currentDays()).isEqualTo(nonLeapMarchMtd.previousDays()).isEqualTo(28);

        // Pacific DST spring-forward (2026-03-08 07:30Z = 2026-03-07 23:30 PST -> latest available 2026-03-05)
        Clock dstSpringBoundary = Clock.fixed(Instant.parse("2026-03-08T07:30:00Z"), ZoneOffset.UTC);
        assertThat(MonthlyComparisonDateResolver.resolveLatestAvailableDate(dstSpringBoundary))
                .isEqualTo(LocalDate.of(2026, 3, 5));

        // Pacific DST fall-back (2026-11-02 07:30Z = 2026-11-01 23:30 PST -> latest available 2026-10-30)
        Clock dstFallBoundary = Clock.fixed(Instant.parse("2026-11-02T07:30:00Z"), ZoneOffset.UTC);
        assertThat(MonthlyComparisonDateResolver.resolveLatestAvailableDate(dstFallBoundary))
                .isEqualTo(LocalDate.of(2026, 10, 30));
    }

    @Test
    void rejectsUnavailableFutureMonthsAndNullClockContract() {
        Clock dec2Clock = Clock.fixed(Instant.parse("2026-12-02T18:00:00Z"), ZoneOffset.UTC);

        assertThatThrownBy(() -> MonthlyComparisonDateResolver.resolveForMonth(dec2Clock, YearMonth.of(2026, 12)))
                .isInstanceOf(InvalidAnalyticsRequestException.class)
                .hasMessageContaining("2026-12");

        assertThatThrownBy(() -> MonthlyComparisonDateResolver.resolveCurrentMonth(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("Clock");
    }
}
