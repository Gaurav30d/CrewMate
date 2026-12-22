package com.crewmate.aigen.dto;

import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * Structured Gemini output for a single personalized content idea candidate.
 * Deliberately excludes persistence fields such as IDs, user IDs, or Vault statuses.
 */
public record GeneratedIdeaCandidate(
        @ToolParam(required = true, description = "Original, concise content idea title (max 200 characters)")
        String title,

        @ToolParam(required = true, description = "Crisp 1-2 sentence core concept or thesis (max 500 characters)")
        String coreConcept,

        @ToolParam(required = true, description = "Actionable outline and key points grounded strictly in supplied context (max 1500 characters)")
        String description,

        @ToolParam(required = true, description = "Relevant content category inferred dynamically from creator context or instructions (max 100 characters)")
        String contentCategory,

        @ToolParam(required = false, description = "Optional matching content pillar or recurring theme (max 150 characters)")
        String contentPillar,

        @ToolParam(required = true, description = "Intended audience segment framed cautiously without fabricating demographics (max 300 characters)")
        String targetAudience,

        @ToolParam(required = true, description = "Concrete opening hook or angle for the content (max 400 characters)")
        String openingHookAngle,

        @ToolParam(required = true, description = "Suggested content format such as tutorial, case study, short breakdown, or story (max 100 characters)")
        String suggestedFormat,

        @ToolParam(required = true, description = "Grounded explanation of why this idea fits the creator based on supplied inputs (max 500 characters)")
        String fitRationale,

        @ToolParam(required = true, description = "Up to 5 exact labels from supplied active accepted/edited Brand Brain attributes, or an empty list if none are provided")
        List<String> relatedBrandBrainAttributes,

        @ToolParam(required = true, description = "Confidence grounded in supplied creator context: HIGH, MEDIUM, or LOW")
        BrandBrainConfidence confidence
) {
}
