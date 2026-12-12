package com.crewmate.social.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * HTTP endpoint and timeout configuration for Google OAuth token exchange and YouTube API calls.
 */
@ConfigurationProperties(prefix = "crewmate.oauth.google.http")
public record GoogleApiProperties(
        String tokenUri,
        String youtubeApiBaseUrl,
        int connectTimeoutMs,
        int readTimeoutMs
) {
    public static final String DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";
    public static final String DEFAULT_YOUTUBE_API_BASE_URL = "https://www.googleapis.com";
    public static final int DEFAULT_CONNECT_TIMEOUT_MS = 3000;
    public static final int DEFAULT_READ_TIMEOUT_MS = 5000;

    public String resolvedTokenUri() {
        return tokenUri != null && !tokenUri.isBlank() ? tokenUri.trim() : DEFAULT_TOKEN_URI;
    }

    public String resolvedYoutubeApiBaseUrl() {
        return youtubeApiBaseUrl != null && !youtubeApiBaseUrl.isBlank()
                ? youtubeApiBaseUrl.trim()
                : DEFAULT_YOUTUBE_API_BASE_URL;
    }

    public int resolvedConnectTimeoutMs() {
        return connectTimeoutMs > 0 ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
    }

    public int resolvedReadTimeoutMs() {
        return readTimeoutMs > 0 ? readTimeoutMs : DEFAULT_READ_TIMEOUT_MS;
    }
}
