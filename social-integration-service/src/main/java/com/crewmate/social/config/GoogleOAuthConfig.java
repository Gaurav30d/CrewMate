package com.crewmate.social.config;

import com.crewmate.social.exception.SocialIntegrationException;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;

/**
 * Validates Google OAuth settings at startup without blocking boot when YouTube credentials
 * are unconfigured, and provides shared runtime configuration checks and UTC clock configuration.
 */
@Configuration
@EnableConfigurationProperties({GoogleOAuthProperties.class, GoogleApiProperties.class, OAuthResultProperties.class})
public class GoogleOAuthConfig {

    public static final String OAUTH_UNCONFIGURED_MESSAGE =
            "YouTube integration is not configured. Configure GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, and GOOGLE_REDIRECT_URI to connect a channel.";

    private static final Logger log = LoggerFactory.getLogger(GoogleOAuthConfig.class);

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
        if (properties.redirectUri() != null && !properties.redirectUri().isBlank()) {
            validateRedirectUri(properties.redirectUri());
        }
        if (!properties.isConfigured()) {
            log.warn("Google OAuth credentials are not configured; YouTube OAuth connection and token refresh are unavailable.");
        }
    }

    /**
     * Ensures Google OAuth credentials are configured and valid before initiating OAuth or refreshing tokens.
     */
    public static void requireConfigured(GoogleOAuthProperties properties) {
        if (properties == null || !properties.isConfigured()) {
            throw new SocialIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, OAUTH_UNCONFIGURED_MESSAGE);
        }
        try {
            validateRedirectUri(properties.redirectUri());
        } catch (IllegalStateException ex) {
            throw new SocialIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, OAUTH_UNCONFIGURED_MESSAGE, ex);
        }
    }

    private static void validateRedirectUri(String redirectUri) {
        URI parsed;
        try {
            parsed = new URI(redirectUri.trim());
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
