package com.crewmate.social.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for Google OAuth 2.0 integration.
 */
@ConfigurationProperties(prefix = "crewmate.oauth.google")
public record GoogleOAuthProperties(
        String clientId,
        String clientSecret,
        String redirectUri
) {
    /**
     * Returns {@code true} only when all required Google OAuth client settings are non-blank.
     */
    public boolean isConfigured() {
        return hasText(clientId) && hasText(clientSecret) && hasText(redirectUri);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
