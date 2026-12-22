package com.crewmate.aigen.dto;

import java.util.List;
import java.util.Objects;

/**
 * Response payload containing generated content ideas and context transparency metadata.
 */
public record GenerateIdeasResponse(
        int ideaCount,
        String language,
        List<GeneratedIdeaItem> ideas,
        IdeationContextSummary contextSummary,
        List<String> limitations
) {
    public GenerateIdeasResponse {
        ideas = ideas == null
                ? List.of()
                : ideas.stream().filter(Objects::nonNull).toList();
        limitations = limitations == null
                ? List.of()
                : limitations.stream().filter(Objects::nonNull).toList();
    }
}
