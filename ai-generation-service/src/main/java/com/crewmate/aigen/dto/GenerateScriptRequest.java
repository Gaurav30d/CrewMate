package com.crewmate.aigen.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for generating a speakable creator script around a selected hook.
 */
public record GenerateScriptRequest(
        @NotBlank(message = "Idea must not be blank")
        @Size(max = 1000, message = "Idea must not exceed 1000 characters")
        String idea,

        @NotBlank(message = "Hook must not be blank")
        @Size(max = 500, message = "Hook must not exceed 500 characters")
        String hook,

        @NotBlank(message = "Niche must not be blank")
        @Size(max = 150, message = "Niche must not exceed 150 characters")
        String niche,

        @Size(max = 300, message = "Target audience must not exceed 300 characters")
        String targetAudience,

        @Size(max = 500, message = "Brand voice must not exceed 500 characters")
        String brandVoice,

        @Size(max = 50, message = "Language must not exceed 50 characters")
        String language,

        @Size(max = 100, message = "Platform must not exceed 100 characters")
        String platform,

        @Min(value = 10, message = "Duration must be between 10 and 600 seconds")
        @Max(value = 600, message = "Duration must be between 10 and 600 seconds")
        Integer durationSeconds
) {
    private static final String DEFAULT_LANGUAGE = "English";
    private static final int DEFAULT_DURATION_SECONDS = 30;

    public GenerateScriptRequest {
        idea = idea != null ? idea.trim() : null;
        hook = hook != null ? hook.trim() : null;
        niche = niche != null ? niche.trim() : null;
        targetAudience = normalizeOptional(targetAudience);
        brandVoice = normalizeOptional(brandVoice);
        language = (language == null || language.isBlank()) ? DEFAULT_LANGUAGE : language.trim();
        platform = normalizeOptional(platform);
        durationSeconds = durationSeconds == null ? DEFAULT_DURATION_SECONDS : durationSeconds;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
