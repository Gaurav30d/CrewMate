package com.crewmate.aigen.dto;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Resolved target month and equivalent previous-month comparison windows in {@code America/Los_Angeles}.
 */
public record MonthlyComparisonWindow(
        YearMonth targetMonth,
        LocalDate currentStartDate,
        LocalDate currentEndDate,
        long currentDays,
        YearMonth comparisonMonth,
        LocalDate previousStartDate,
        LocalDate previousEndDate,
        long previousDays,
        boolean partialMonthToDate
) {
}
