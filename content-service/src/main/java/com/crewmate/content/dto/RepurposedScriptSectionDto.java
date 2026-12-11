package com.crewmate.content.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Single ordered script section stored inside a saved repurposed video draft.
 */
public record RepurposedScriptSectionDto(
        @NotBlank(message = "Section label must not be blank")
        @Size(max = 100, message = "Section label must not exceed 100 characters")
        String label,

        @NotBlank(message = "Section spokenText must not be blank")
        @Size(max = 2000, message = "Section spokenText must not exceed 2000 characters")
        String spokenText,

        @Size(max = 500, message = "Visual suggestion must not exceed 500 characters")
        String visualSuggestion
) {
    public RepurposedScriptSectionDto {
        label = label != null ? label.trim() : null;
        spokenText = spokenText != null ? spokenText.trim() : null;
        visualSuggestion = normalizeOptional(visualSuggestion);
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
