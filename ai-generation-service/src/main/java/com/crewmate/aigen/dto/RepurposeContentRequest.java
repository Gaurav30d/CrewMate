package com.crewmate.aigen.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Request payload for transforming either a saved Content Library item or inline source text
 * into platform-specific formats.
 */
public record RepurposeContentRequest(
        UUID libraryItemId,

        SourceContentType sourceType,

        @Size(max = 200, message = "Source title must not exceed 200 characters")
        String sourceTitle,

        @Size(max = 10000, message = "Source content must not exceed 10000 characters")
        String sourceContent,

        @NotEmpty(message = "At least one target platform is required")
        @Size(max = 4, message = "At most 4 target platforms may be requested")
        List<RepurposeTargetPlatform> targetPlatforms,

        @Size(max = 150, message = "Niche must not exceed 150 characters")
        String niche,

        @Size(max = 300, message = "Target audience must not exceed 300 characters")
        String targetAudience,

        @Size(max = 500, message = "Brand voice must not exceed 500 characters")
        String brandVoice,

        @Size(max = 50, message = "Language must not exceed 50 characters")
        String language,

        @Size(max = 500, message = "Additional instructions must not exceed 500 characters")
        String additionalInstructions
) {
    private static final String DEFAULT_LANGUAGE = "English";

    public RepurposeContentRequest {
        sourceTitle = normalizeOptional(sourceTitle);
        sourceContent = sourceContent != null ? sourceContent.trim() : null;
        targetPlatforms = targetPlatforms != null
                ? Collections.unmodifiableList(new ArrayList<>(targetPlatforms))
                : null;
        niche = normalizeOptional(niche);
        targetAudience = normalizeOptional(targetAudience);
        brandVoice = normalizeOptional(brandVoice);
        language = (language == null || language.isBlank()) ? DEFAULT_LANGUAGE : language.trim();
        additionalInstructions = normalizeOptional(additionalInstructions);
    }

    @AssertTrue(message = "Provide either libraryItemId or inline source fields, not both")
    public boolean isExclusiveSourceMode() {
        return libraryItemId == null || !hasAnyInlineSourceField();
    }

    @AssertTrue(message = "Either libraryItemId or inline source content must be provided")
    public boolean isSourceProvided() {
        return libraryItemId != null || hasAnyInlineSourceField();
    }

    @AssertTrue(message = "Inline mode requires sourceType and non-blank sourceContent")
    public boolean isInlineSourceComplete() {
        if (libraryItemId != null || !hasAnyInlineSourceField()) {
            return true;
        }
        return sourceType != null && sourceContent != null && !sourceContent.isBlank();
    }

    @AssertTrue(message = "Target platforms must be unique and non-null")
    public boolean isTargetPlatformsUniqueAndNonNull() {
        if (targetPlatforms == null || targetPlatforms.isEmpty()) {
            return true;
        }
        if (targetPlatforms.stream().anyMatch(Objects::isNull)) {
            return false;
        }
        return new HashSet<>(targetPlatforms).size() == targetPlatforms.size();
    }

    private boolean hasAnyInlineSourceField() {
        return sourceType != null || sourceTitle != null || sourceContent != null;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
