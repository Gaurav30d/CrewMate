package com.crewmate.notification.service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Formats UTC {@link Instant} values into human-readable IST strings for user-facing reminders.
 */
public final class IstDateTimeFormatter {

    public static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    public static final String PATTERN = "MMMM d, uuuu 'at' h:mm a z";
    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern(PATTERN, Locale.ENGLISH).withZone(IST_ZONE);

    private IstDateTimeFormatter() {
    }

    /**
     * Formats the given instant in IST, returning {@code null} when {@code instant} is {@code null}.
     */
    public static String format(Instant instant) {
        return instant != null ? FORMATTER.format(instant) : null;
    }

    /**
     * Formats the given instant in IST, returning {@code fallback} when {@code instant} is {@code null}.
     */
    public static String formatOrDefault(Instant instant, String fallback) {
        return instant != null ? FORMATTER.format(instant) : fallback;
    }
}
