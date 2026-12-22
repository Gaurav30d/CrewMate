package com.crewmate.aigen.dto;

import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * Top-level structured Gemini output for a personalized ideation pass.
 */
public record GeneratedIdeasPayload(
        @ToolParam(required = true, description = "Exact requested number of distinct, personalized content ideas")
        List<GeneratedIdeaCandidate> ideas,

        @ToolParam(required = true, description = "Explicit context or analytical limitations such as missing Brand Brain, missing YouTube data, or metadata-only history")
        List<String> limitations
) {
}
