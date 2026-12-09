package com.crewmate.auth.dto;

import java.util.UUID;

/**
 * Minimal user contact response exposed strictly to authenticated internal services.
 */
public record InternalUserEmailResponse(
        UUID userId,
        String email
) {
}
