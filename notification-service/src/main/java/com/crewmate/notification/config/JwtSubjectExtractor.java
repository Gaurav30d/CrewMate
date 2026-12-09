package com.crewmate.notification.config;

import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

/**
 * Extracts and validates the authenticated user's UUID from a Spring Security {@link Jwt}.
 */
public final class JwtSubjectExtractor {

    private JwtSubjectExtractor() {
    }

    public static UUID extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new InsufficientAuthenticationException("Missing authentication token");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new InsufficientAuthenticationException("Invalid token subject", ex);
        }
    }
}
