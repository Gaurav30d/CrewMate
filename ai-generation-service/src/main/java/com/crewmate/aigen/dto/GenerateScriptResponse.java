package com.crewmate.aigen.dto;

import java.util.List;

/**
 * Safe structured response payload containing a creator-ready script.
 */
public record GenerateScriptResponse(
        String title,
        String hook,
        List<ScriptSection> sections,
        String callToAction,
        int estimatedDurationSeconds
) {
}
