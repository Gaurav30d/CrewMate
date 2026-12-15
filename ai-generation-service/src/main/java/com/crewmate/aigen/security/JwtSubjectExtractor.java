package com.crewmate.aigen.security;

import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

/**
 * Extracts and validates the authenticated user's UUID subject and raw bearer token from a {@link Jwt}.
 */
public final class JwtSubjectExtractor {

    private JwtSubjectExtractor() {
    }

    public static UUID extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new InsufficientAuthenticationException("Missing authentication token");
        }
        try {
            return UUID.fromString(jwt.getSubject().trim());
        } catch (IllegalArgumentException ex) {
            throw new InsufficientAuthenticationException("Invalid authenticated user context", ex);
        }
    }

    public static String extractBearerToken(Jwt jwt) {
        if (jwt == null || jwt.getTokenValue() == null || jwt.getTokenValue().isBlank()) {
            throw new InsufficientAuthenticationException("Missing authentication token");
        }
        return jwt.getTokenValue();
    }
}
