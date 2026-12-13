package com.crewmate.social.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class YouTubeAnalyticsValidationSupportTest {

    // 2026-12-14T06:00:00Z is 2026-12-13 22:00 PST (America/Los_Angeles)
    private static final Clock FIXED_UTC_BOUNDARY_CLOCK =
            Clock.fixed(Instant.parse("2026-12-14T06:00:00Z"), ZoneOffset.UTC);

    @Test
    void resolvesDefault28DayWindowInPacificTimeWithTwoDayReportingLag() {
        var resolved = YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(
                FIXED_UTC_BOUNDARY_CLOCK,
                null,
                null
        );

        assertThat(resolved.endDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(resolved.startDate()).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(ChronoUnit.DAYS.between(resolved.startDate(), resolved.endDate()) + 1).isEqualTo(28);
    }

    @Test
    void preservesExplicitDatesAndRejectsReversedOrOver365InclusiveDays() {
        LocalDate explicitStart = LocalDate.of(2026, 12, 1);
        LocalDate explicitEnd = LocalDate.of(2026, 12, 14);
        var explicit = YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(
                FIXED_UTC_BOUNDARY_CLOCK,
                explicitStart,
                explicitEnd
        );
        assertThat(explicit.startDate()).isEqualTo(explicitStart);
        assertThat(explicit.endDate()).isEqualTo(explicitEnd);

        // Reversed range rejected
        assertThatThrownBy(() -> YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(
                FIXED_UTC_BOUNDARY_CLOCK,
                LocalDate.of(2026, 12, 10),
                LocalDate.of(2026, 12, 5)
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("startDate");

        // Exactly 365 inclusive days allowed
        var maxAllowed = YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(
                FIXED_UTC_BOUNDARY_CLOCK,
                LocalDate.of(2025, 12, 12),
                LocalDate.of(2026, 12, 11)
        );
        assertThat(ChronoUnit.DAYS.between(maxAllowed.startDate(), maxAllowed.endDate()) + 1).isEqualTo(365);

        // 366 inclusive days rejected
        assertThatThrownBy(() -> YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(
                FIXED_UTC_BOUNDARY_CLOCK,
                LocalDate.of(2025, 12, 11),
                LocalDate.of(2026, 12, 11)
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("365");
    }

    @Test
    void enforcesVideoPageSizeDefaultAndBounds1To10() {
        assertThat(YouTubeAnalyticsValidationSupport.validateVideoPageSize(null)).isEqualTo(10);
        assertThat(YouTubeAnalyticsValidationSupport.validateVideoPageSize(1)).isEqualTo(1);
        assertThat(YouTubeAnalyticsValidationSupport.validateVideoPageSize(10)).isEqualTo(10);

        assertThatThrownBy(() -> YouTubeAnalyticsValidationSupport.validateVideoPageSize(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 and 10");
        assertThatThrownBy(() -> YouTubeAnalyticsValidationSupport.validateVideoPageSize(-3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 and 10");
        assertThatThrownBy(() -> YouTubeAnalyticsValidationSupport.validateVideoPageSize(11))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 and 10");
    }
}
