package com.crewmate.content.dto;

import com.crewmate.content.entity.IdeaStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating or updating a content idea.
 */
public record IdeaRequest(
        @NotBlank(message = "Title must not be blank")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,

        @Size(max = 100, message = "Category must not exceed 100 characters")
        String category,

        IdeaStatus status
) {
    public IdeaRequest {
        title = title != null ? title.trim() : null;
        description = description != null ? description.trim() : null;
        category = category != null ? category.trim() : null;
    }
}
