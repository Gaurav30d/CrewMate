package com.crewmate.auth.dto;

import java.util.UUID;

/**
 * Safe user details returned after successful registration.
 */
public record RegisterResponse(
        UUID id,
        String name,
        String email
) {
}
