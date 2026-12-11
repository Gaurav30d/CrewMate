package com.crewmate.aigen.dto;

import java.util.List;
import java.util.UUID;

/**
 * Structured response payload containing repurposed outputs for the requested platforms.
 */
public record RepurposeContentResponse(
        UUID sourceLibraryItemId,
        SourceContentType sourceType,
        String sourceTitle,
        String language,
        List<RepurposedOutput> outputs
) {
}
