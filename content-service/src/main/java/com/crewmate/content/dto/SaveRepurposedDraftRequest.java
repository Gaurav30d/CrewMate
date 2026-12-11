package com.crewmate.content.dto;

import com.crewmate.content.entity.RepurposedPlatform;
import com.crewmate.content.entity.RepurposedSourceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Request payload for saving an approved or creator-edited repurposed draft to Content Library.
 */
public record SaveRepurposedDraftRequest(
        @NotNull(message = "Platform is required")
        RepurposedPlatform platform,

        UUID sourceLibraryItemId,

        RepurposedSourceType sourceType,

        @NotBlank(message = "Title must not be blank")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,

        @NotBlank(message = "Hook must not be blank")
        @Size(max = 1000, message = "Hook must not exceed 1000 characters")
        String hook,

        @Size(max = 20, message = "Sections must not exceed 20 items")
        List<@NotNull(message = "Script section must not be null") @Valid RepurposedScriptSectionDto> sections,

        @Size(max = 8000, message = "Body must not exceed 8000 characters")
        String body,

        @Size(max = 2200, message = "Caption must not exceed 2200 characters")
        String caption,

        @NotBlank(message = "Call to action must not be blank")
        @Size(max = 1000, message = "Call to action must not exceed 1000 characters")
        String callToAction,

        @Size(max = 30, message = "Hashtags must not exceed 30 entries")
        List<@Size(max = 100, message = "Each hashtag must not exceed 100 characters") String> hashtags,

        @Min(value = 1, message = "Estimated duration must be at least 1 second")
        @Max(value = 3600, message = "Estimated duration must not exceed 3600 seconds")
        Integer estimatedDurationSeconds
) {
    public SaveRepurposedDraftRequest {
        title = title != null ? title.trim() : null;
        hook = hook != null ? hook.trim() : null;
        sections = sections != null
                ? Collections.unmodifiableList(new ArrayList<>(sections))
                : List.of();
        body = normalizeOptional(body);
        caption = normalizeOptional(caption);
        callToAction = callToAction != null ? callToAction.trim() : null;
        hashtags = normalizeHashtags(hashtags);
    }

    @AssertTrue(message = "Video platforms require at least one script section and a positive estimatedDurationSeconds")
    public boolean isVideoPlatformValid() {
        if (platform != RepurposedPlatform.INSTAGRAM_REEL && platform != RepurposedPlatform.YOUTUBE_SHORT) {
            return true;
        }
        return sections != null && !sections.isEmpty()
                && estimatedDurationSeconds != null && estimatedDurationSeconds > 0;
    }

    @AssertTrue(message = "Written platforms require a non-blank body")
    public boolean isWrittenPlatformValid() {
        if (platform != RepurposedPlatform.LINKEDIN_POST && platform != RepurposedPlatform.INSTAGRAM_CAPTION) {
            return true;
        }
        return body != null && !body.isBlank();
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static List<String> normalizeHashtags(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>(raw.size());
        for (String entry : raw) {
            if (entry != null && !entry.isBlank()) {
                normalized.add(entry.trim());
            }
        }
        return List.copyOf(normalized);
    }
}
