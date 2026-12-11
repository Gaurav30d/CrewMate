package com.crewmate.content.dto;

import java.util.List;

/**
 * Response payload returning all saved repurposed drafts from an atomic batch save operation.
 */
public record SaveRepurposedDraftsBatchResponse(
        List<RepurposedLibraryItemResponse> items
) {
}
