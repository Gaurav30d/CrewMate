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
}
