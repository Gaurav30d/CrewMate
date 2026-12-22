package com.crewmate.aigen.dto;

import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * Top-level structured Gemini output for a YouTube Brand Brain content analysis pass.
 */
public record GeneratedBrandBrainAnalysis(
        @ToolParam(required = true, description = "Concise summary of the creator's published content based strictly on supplied metadata (max 2000 characters)")
        String analysisSummary,

        @ToolParam(required = true, description = "Up to 25 evidence-backed findings across pillars, recurring themes, formats, tone, audience hypotheses, covered topics, and content gaps")
        List<GeneratedBrandBrainAttribute> attributes,

        @ToolParam(required = true, description = "Explicit analytical limitations such as metadata-only analysis without transcripts, video playback, or performance metrics")
        List<String> limitations
) {
}
