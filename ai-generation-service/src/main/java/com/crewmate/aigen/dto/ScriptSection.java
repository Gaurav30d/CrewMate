package com.crewmate.aigen.dto;

/**
 * Single ordered section of a generated creator script.
 */
public record ScriptSection(
        String label,
        String spokenText,
        String visualSuggestion
) {
}
