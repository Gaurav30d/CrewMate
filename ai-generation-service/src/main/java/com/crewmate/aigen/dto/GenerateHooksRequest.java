package com.crewmate.aigen.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for generating content hooks with Gemini.
 */
public record GenerateHooksRequest(
        @NotBlank(message = "Idea must not be blank")
        @Size(max = 1000, message = "Idea must not exceed 1000 characters")
        String idea,

        @NotBlank(message = "Niche must not be blank")
        @Size(max = 150, message = "Niche must not exceed 150 characters")
        String niche,

        @Size(max = 300, message = "Target audience must not exceed 300 characters")
        String targetAudience,

        @Size(max = 500, message = "Brand voice must not exceed 500 characters")
        String brandVoice,

        @Size(max = 50, message = "Language must not exceed 50 characters")
        String language,

        @Min(value = 1, message = "Hook count must be between 1 and 10")
        @Max(value = 10, message = "Hook count must be between 1 and 10")
        Integer hookCount
) {
    private static final String DEFAULT_LANGUAGE = "English";
    private static final int DEFAULT_HOOK_COUNT = 5;

    public GenerateHooksRequest {
        idea = idea != null ? idea.trim() : null;
        niche = niche != null ? niche.trim() : null;
        targetAudience = normalizeOptional(targetAudience);
        brandVoice = normalizeOptional(brandVoice);
        language = (language == null || language.isBlank()) ? DEFAULT_LANGUAGE : language.trim();
        hookCount = hookCount == null ? DEFAULT_HOOK_COUNT : hookCount;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
