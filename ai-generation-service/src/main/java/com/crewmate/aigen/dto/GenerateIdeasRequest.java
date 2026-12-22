package com.crewmate.aigen.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request payload for generating personalized content ideas grounded in creator context.
 */
public record GenerateIdeasRequest(
        @Min(value = MIN_IDEA_COUNT, message = "ideaCount must be between 1 and 10")
        @Max(value = MAX_IDEA_COUNT, message = "ideaCount must be between 1 and 10")
        Integer ideaCount,

        @Size(max = MAX_LANGUAGE_LENGTH, message = "language must not exceed 50 characters")
        String language,

        @Size(max = MAX_INSTRUCTIONS_LENGTH, message = "instructions must not exceed 500 characters")
        String instructions,

        @Size(max = MAX_PREFERRED_FORMAT_LENGTH, message = "preferredFormat must not exceed 100 characters")
        String preferredFormat,

        UUID accountId,

        Boolean includeUnlisted
) {
    public static final int DEFAULT_IDEA_COUNT = 5;
    public static final int MIN_IDEA_COUNT = 1;
    public static final int MAX_IDEA_COUNT = 10;
    public static final int MAX_LANGUAGE_LENGTH = 50;
    public static final int MAX_INSTRUCTIONS_LENGTH = 500;
    public static final int MAX_PREFERRED_FORMAT_LENGTH = 100;
    public static final String DEFAULT_LANGUAGE = "English";

    public GenerateIdeasRequest {
        ideaCount = ideaCount != null ? ideaCount : DEFAULT_IDEA_COUNT;
        language = (language == null || language.isBlank()) ? DEFAULT_LANGUAGE : language.trim();
        instructions = normalizeOptional(instructions);
        preferredFormat = normalizeOptional(preferredFormat);
        includeUnlisted = Boolean.TRUE.equals(includeUnlisted);
    }

    @AssertTrue(message = "includeUnlisted requires accountId")
    public boolean isIncludeUnlistedValidForAccount() {
        return !Boolean.TRUE.equals(includeUnlisted) || accountId != null;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
