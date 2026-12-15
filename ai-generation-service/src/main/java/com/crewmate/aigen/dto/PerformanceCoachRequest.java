package com.crewmate.aigen.dto;

import jakarta.validation.constraints.NotNull;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.UUID;

/**
 * Request payload for generating an AI Performance Coach report for a connected YouTube account.
 */
public record PerformanceCoachRequest(
        @NotNull(message = "Account ID is required")
        UUID accountId,

        @JsonDeserialize(using = StrictYearMonthDeserializer.class)
        YearMonth month
) {

    /**
     * Rejects empty/whitespace strings, malformed month strings (e.g. {@code 2026-1} or {@code 2026-13}),
     * and non-string tokens (e.g. numeric values) instead of silently coercing them to null.
     */
    public static final class StrictYearMonthDeserializer extends ValueDeserializer<YearMonth> {

        private static final DateTimeFormatter STRICT_YEAR_MONTH = DateTimeFormatter.ofPattern("uuuu-MM");

        @Override
        public YearMonth deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
            if (parser.currentToken() == JsonToken.VALUE_NULL) {
                return null;
            }
            if (parser.currentToken() != JsonToken.VALUE_STRING) {
                return (YearMonth) context.handleUnexpectedToken(YearMonth.class, parser);
            }
            String raw = parser.getString();
            if (raw == null || raw.isBlank()) {
                throw context.weirdStringException(raw, YearMonth.class, "Month must use YYYY-MM format");
            }
            try {
                return YearMonth.parse(raw, STRICT_YEAR_MONTH);
            } catch (DateTimeParseException ex) {
                throw context.weirdStringException(raw, YearMonth.class, "Month must use YYYY-MM format");
            }
        }
    }
}
