package com.crewmate.content.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating the title and/or content of a saved library item.
 */
public record UpdateLibraryItemRequest(
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,

        @Size(max = 10000, message = "Content must not exceed 10000 characters")
        String content
) {
    public UpdateLibraryItemRequest {
        title = title != null ? title.trim() : null;
        content = content != null ? content.trim() : null;
    }

    @AssertTrue(message = "At least one of title or content must be provided and non-blank")
    public boolean isValidUpdate() {
        if (title == null && content == null) {
            return false;
        }
        if (title != null && title.isBlank()) {
            return false;
        }
        return content == null || !content.isBlank();
    }
}
