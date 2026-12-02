package com.crewmate.content.dto;

import com.crewmate.content.entity.ContentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for saving a generated hook or script to the Content Library.
 */
public record CreateLibraryItemRequest(
        @NotBlank(message = "Title must not be blank")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,

        @NotNull(message = "Content type is required")
        ContentType contentType,

        @NotBlank(message = "Content must not be blank")
        @Size(max = 10000, message = "Content must not exceed 10000 characters")
        String content
) {
    public CreateLibraryItemRequest {
        title = title != null ? title.trim() : null;
        content = content != null ? content.trim() : null;
    }
}
