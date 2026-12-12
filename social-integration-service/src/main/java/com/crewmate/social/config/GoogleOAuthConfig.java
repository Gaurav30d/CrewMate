package com.crewmate.social.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;

/**
 * Validates required Google OAuth settings at startup and provides shared UTC clock configuration.
 */
@Configuration
@EnableConfigurationProperties({GoogleOAuthProperties.class, GoogleApiProperties.class})
public class GoogleOAuthConfig {

    private final GoogleOAuthProperties properties;

    public GoogleOAuthConfig(GoogleOAuthProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void validateConfiguration() {
        validate(properties);
    }

    static void validate(GoogleOAuthProperties properties) {
        if (properties == null) {
            throw new IllegalStateException("Google OAuth properties must be configured");
        }
        if (properties.clientId() == null || properties.clientId().isBlank()) {
            throw new IllegalStateException("Google OAuth client ID must be configured via GOOGLE_CLIENT_ID");
        }
        if (properties.clientSecret() == null || properties.clientSecret().isBlank()) {
            throw new IllegalStateException(
                    "Google OAuth client secret must be configured via GOOGLE_CLIENT_SECRET"
            );
        }
        if (properties.redirectUri() == null || properties.redirectUri().isBlank()) {
            throw new IllegalStateException(
                    "Google OAuth redirect URI must be configured via GOOGLE_REDIRECT_URI"
            );
        }

        URI parsed;
        try {
            parsed = new URI(properties.redirectUri().trim());
        } catch (URISyntaxException ex) {
            throw new IllegalStateException("GOOGLE_REDIRECT_URI must be a valid URI", ex);
        }

        String scheme = parsed.getScheme();
        if (scheme == null
                || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                || parsed.getHost() == null
                || parsed.getHost().isBlank()) {
            throw new IllegalStateException(
                    "GOOGLE_REDIRECT_URI must be an absolute http or https URL"
            );
        }
    }

    @Bean
    public Clock utcClock() {
        return Clock.systemUTC();
    }
}
