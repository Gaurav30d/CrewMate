package com.crewmate.aigen.dto;

import java.util.List;

/**
 * Repurposed content item tailored to a single target platform.
 */
public record RepurposedOutput(
        RepurposeTargetPlatform platform,
        String title,
        String hook,
        List<ScriptSection> sections,
        String body,
        String caption,
        String callToAction,
        List<String> hashtags,
        Integer estimatedDurationSeconds
) {
}
