package com.crewmate.social.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

/**
 * Frontend page that receives the browser after the Google OAuth callback.
 *
 * <p>The target comes only from configuration, never from the request, so the callback cannot be
 * used as an open redirect. When blank, the callback answers with JSON instead.
 */
@ConfigurationProperties(prefix = "crewmate.oauth.result")
public record OAuthResultProperties(String redirectUri) {

    private static final String RESULT_PARAMETER = "youtube";

    public OAuthResultProperties {
        redirectUri = redirectUri != null ? redirectUri.trim() : "";
        if (!redirectUri.isEmpty()) {
            URI parsed = URI.create(redirectUri);
            boolean http = "http".equalsIgnoreCase(parsed.getScheme()) || "https".equalsIgnoreCase(parsed.getScheme());
            if (!http || parsed.getHost() == null) {
                throw new IllegalArgumentException("OAUTH_RESULT_REDIRECT_URI must be an absolute http or https URL");
            }
        }
    }

    public boolean isConfigured() {
        return !redirectUri.isEmpty();
    }

    public URI forResult(String result) {
        return UriComponentsBuilder.fromUriString(redirectUri)
                .replaceQueryParam(RESULT_PARAMETER, result)
                .build()
                .toUri();
    }
}
