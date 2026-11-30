package com.crewmate.auth.dto;

import java.util.UUID;

/**
 * Safe authenticated user details returned in API responses.
 */
public record UserResponse(
        UUID id,
        String name,
        String email
) {
}
