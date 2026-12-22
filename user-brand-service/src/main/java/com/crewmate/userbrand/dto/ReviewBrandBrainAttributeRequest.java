package com.crewmate.userbrand.dto;

import com.crewmate.userbrand.entity.BrandBrainReviewAction;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for accepting, rejecting, or editing a Brand Brain attribute.
 */
public record ReviewBrandBrainAttributeRequest(
        @NotNull(message = "action is required")
        BrandBrainReviewAction action,

        @Size(max = 200, message = "label must not exceed 200 characters")
        String label,

        @Size(max = 1000, message = "description must not exceed 1000 characters")
        String description,

        Boolean hypothesis
) {
}
