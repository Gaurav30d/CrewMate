package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.InvalidAnalyticsRequestException;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Computes monthly YouTube reporting and previous-month comparison windows using
 * {@code America/Los_Angeles} and a conservative 2-day reporting delay.
 */
public final class MonthlyComparisonDateResolver {

    public static final ZoneId YOUTUBE_REPORTING_ZONE = ZoneId.of("America/Los_Angeles");
    public static final long DEFAULT_REPORTING_LAG_DAYS = 2L;

    private MonthlyComparisonDateResolver() {
    }

    /**
     * Resolves the latest month with available reporting data (current reporting month), comparing
     * month-to-date days against the exact same number of elapsed days in the previous month.
     */
    public static MonthlyComparisonWindow resolveCurrentMonth(Clock clock) {
        LocalDate latestAvailableDate = resolveLatestAvailableDate(clock);
        return resolveForMonth(clock, YearMonth.from(latestAvailableDate));
    }

    /**
     * Resolves the most recent completely elapsed calendar month, comparing it against the previous
     * complete calendar month.
     */
    public static MonthlyComparisonWindow resolvePreviousCompleteMonth(Clock clock) {
        LocalDate latestAvailableDate = resolveLatestAvailableDate(clock);
        YearMonth currentReportingMonth = YearMonth.from(latestAvailableDate);
        YearMonth latestCompleteMonth = latestAvailableDate.equals(currentReportingMonth.atEndOfMonth())
                ? currentReportingMonth
                : currentReportingMonth.minusMonths(1);
        return resolveForMonth(clock, latestCompleteMonth);
    }

    /**
     * Resolves either the specified {@code selectedMonth} or defaults to the current reporting month when null.
     *
     * <p>If {@code selectedMonth} is partially elapsed relative to the latest available reporting date,
     * both current and previous periods are capped to {@code Math.min(elapsedDays, comparisonMonth.lengthOfMonth())}
     * so current-month and previous-month windows remain strictly equivalent in day count (e.g. partial
     * March against February). If {@code selectedMonth} is complete, it compares full calendar months.
     */
    public static MonthlyComparisonWindow resolveForMonth(Clock clock, YearMonth selectedMonth) {
        Objects.requireNonNull(clock, "Clock is required");
        LocalDate latestAvailableDate = resolveLatestAvailableDate(clock);
        YearMonth targetMonth = selectedMonth != null ? selectedMonth : YearMonth.from(latestAvailableDate);

        LocalDate targetStart = targetMonth.atDay(1);
        if (targetStart.isAfter(latestAvailableDate)) {
            throw new InvalidAnalyticsRequestException(
                    "Reporting data is not yet available for month " + targetMonth
            );
        }

        YearMonth comparisonMonth = targetMonth.minusMonths(1);
        LocalDate targetEndOfMonth = targetMonth.atEndOfMonth();

        boolean partialMonthToDate = latestAvailableDate.isBefore(targetEndOfMonth);
        if (partialMonthToDate) {
            int elapsedDays = (int) (ChronoUnit.DAYS.between(targetStart, latestAvailableDate) + 1);
            int equivalentDays = Math.min(elapsedDays, comparisonMonth.lengthOfMonth());
            LocalDate currentEnd = targetMonth.atDay(equivalentDays);
            LocalDate previousStart = comparisonMonth.atDay(1);
            LocalDate previousEnd = comparisonMonth.atDay(equivalentDays);
            return new MonthlyComparisonWindow(
                    targetMonth,
                    targetStart,
                    currentEnd,
                    equivalentDays,
                    comparisonMonth,
                    previousStart,
                    previousEnd,
                    equivalentDays,
                    true
            );
        }

        long currentDays = targetMonth.lengthOfMonth();
        long previousDays = comparisonMonth.lengthOfMonth();
        return new MonthlyComparisonWindow(
                targetMonth,
                targetStart,
                targetEndOfMonth,
                currentDays,
                comparisonMonth,
                comparisonMonth.atDay(1),
                comparisonMonth.atEndOfMonth(),
                previousDays,
                false
        );
    }

    public static LocalDate resolveLatestAvailableDate(Clock clock) {
        Objects.requireNonNull(clock, "Clock is required");
        return LocalDate.now(clock.withZone(YOUTUBE_REPORTING_ZONE)).minusDays(DEFAULT_REPORTING_LAG_DAYS);
    }
}
