package com.crewmate.aigen.dto;

import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * Structured Gemini output for a single Brand Brain finding grounded in YouTube metadata.
 * Deliberately excludes persistence {@code source} and {@code reviewStatus}, which are assigned server-side.
 */
public record GeneratedBrandBrainAttribute(
        @ToolParam(required = true, description = "One of PILLAR, RECURRING_THEME, CONTENT_FORMAT, TONE_STYLE, AUDIENCE_HYPOTHESIS, COVERED_TOPIC, or CONTENT_GAP")
        BrandBrainAttributeType type,

        @ToolParam(required = true, description = "Concise attribute label (max 200 characters)")
        String label,

        @ToolParam(required = true, description = "Concise evidence-backed explanation (max 1000 characters)")
        String description,

        @ToolParam(required = true, description = "Confidence level based on observed metadata evidence: HIGH, MEDIUM, or LOW")
        BrandBrainConfidence confidence,

        @ToolParam(required = true, description = "Must be true for AUDIENCE_HYPOTHESIS and false for all other attribute types")
        boolean hypothesis,

        @ToolParam(required = true, description = "Short evidence summary referencing observed video metadata (max 500 characters)")
        String evidenceSummary,

        @ToolParam(required = true, description = "Distinct videoId values from the provided YouTube video list that support this attribute")
        List<String> citedVideoIds
) {
}
