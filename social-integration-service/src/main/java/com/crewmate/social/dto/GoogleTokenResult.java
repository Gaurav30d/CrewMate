package com.crewmate.social.dto;

import java.time.Instant;

/**
 * Validated token metadata returned by Google's OAuth 2.0 token endpoint.
 * Internal service DTO only; must never be serialized to HTTP responses.
 */
public record GoogleTokenResult(
        String accessToken,
        String refreshToken,
        Instant expiresAt,
        String grantedScopes,
        String tokenType
) {
}
