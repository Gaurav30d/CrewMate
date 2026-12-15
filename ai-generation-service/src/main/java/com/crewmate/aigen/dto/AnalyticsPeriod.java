package com.crewmate.aigen.dto;

import java.time.LocalDate;

/**
 * Inclusive reporting window bounds ({@code America/Los_Angeles}) used for a comparison period.
 */
public record AnalyticsPeriod(
        LocalDate startDate,
        LocalDate endDate
) {
}
