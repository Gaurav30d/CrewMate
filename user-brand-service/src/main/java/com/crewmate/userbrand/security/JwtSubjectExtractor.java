package com.crewmate.userbrand.security;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.UUID;

/**
 * Extracts and validates the authenticated CrewMate user UUID from a verified JWT.
 */
@Component
public class JwtSubjectExtractor {

    public UUID extractUserId(Jwt jwt) {
        if (jwt == null || !StringUtils.hasText(jwt.getSubject())) {
            throw new BadCredentialsException("JWT subject is missing");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new BadCredentialsException("JWT subject is invalid");
        }
    }
}
