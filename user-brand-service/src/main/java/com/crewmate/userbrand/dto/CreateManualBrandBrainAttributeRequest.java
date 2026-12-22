package com.crewmate.userbrand.dto;

import com.crewmate.userbrand.entity.BrandBrainAttributeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for manually adding a creator-confirmed Brand Brain attribute.
 */
public record CreateManualBrandBrainAttributeRequest(
        @NotNull(message = "attributeType is required")
        BrandBrainAttributeType attributeType,

        @NotBlank(message = "label is required")
        @Size(max = 200, message = "label must not exceed 200 characters")
        String label,

        @Size(max = 1000, message = "description must not exceed 1000 characters")
        String description,

        Boolean hypothesis
) {
}
