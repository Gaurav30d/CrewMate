package com.crewmate.notification.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class IstDateTimeFormatterTest {

    @Test
    void formatsUtcInstantToHumanReadableIstWithAmPm() {
        Instant utcInstant = Instant.parse("2026-12-09T13:05:00Z");

        assertThat(IstDateTimeFormatter.format(utcInstant))
                .isEqualTo("December 9, 2026 at 6:35 PM IST");
        assertThat(IstDateTimeFormatter.formatOrDefault(utcInstant, "Not specified"))
                .isEqualTo("December 9, 2026 at 6:35 PM IST");
    }

    @Test
    void handlesMidnightRolloverAndNoonBoundariesInIst() {
        assertThat(IstDateTimeFormatter.format(Instant.parse("2026-12-09T20:15:00Z")))
                .isEqualTo("December 10, 2026 at 1:45 AM IST");
        assertThat(IstDateTimeFormatter.format(Instant.parse("2026-12-10T18:30:00Z")))
                .isEqualTo("December 11, 2026 at 12:00 AM IST");
        assertThat(IstDateTimeFormatter.format(Instant.parse("2026-12-10T06:30:00Z")))
                .isEqualTo("December 10, 2026 at 12:00 PM IST");
    }

    @Test
    void handlesNullInstantSafely() {
        assertThat(IstDateTimeFormatter.format(null)).isNull();
        assertThat(IstDateTimeFormatter.formatOrDefault(null, "Not specified"))
                .isEqualTo("Not specified");
    }
}
