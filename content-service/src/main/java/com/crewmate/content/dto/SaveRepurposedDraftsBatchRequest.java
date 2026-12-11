package com.crewmate.content.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Request payload for atomically saving multiple selected repurposed drafts.
 */
public record SaveRepurposedDraftsBatchRequest(
        @NotEmpty(message = "At least one repurposed draft must be provided")
        @Size(max = 10, message = "At most 10 drafts may be saved in a single batch")
        List<@NotNull(message = "Draft item must not be null") @Valid SaveRepurposedDraftRequest> drafts
) {
    public SaveRepurposedDraftsBatchRequest {
        drafts = drafts != null
                ? Collections.unmodifiableList(new ArrayList<>(drafts))
                : null;
    }
}
