package com.crewmate.auth.dto;

/**
 * Response payload returned upon successful authentication.
 */
public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        UserResponse user
) {
}
