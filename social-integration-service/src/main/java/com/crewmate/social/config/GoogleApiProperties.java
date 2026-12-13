package com.crewmate.social.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * HTTP endpoint and timeout configuration for Google OAuth, YouTube Data API, and YouTube Analytics API calls.
 */
@ConfigurationProperties(prefix = "crewmate.oauth.google.http")
public record GoogleApiProperties(
        String tokenUri,
        String youtubeApiBaseUrl,
        String youtubeAnalyticsBaseUrl,
        int connectTimeoutMs,
        int readTimeoutMs
) {
    public static final String DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";
    public static final String DEFAULT_YOUTUBE_API_BASE_URL = "https://www.googleapis.com";
    public static final String DEFAULT_YOUTUBE_ANALYTICS_BASE_URL = "https://youtubeanalytics.googleapis.com";
    public static final int DEFAULT_CONNECT_TIMEOUT_MS = 3000;
    public static final int DEFAULT_READ_TIMEOUT_MS = 5000;

    @ConstructorBinding
    public GoogleApiProperties {
    }

    public GoogleApiProperties(
            String tokenUri,
            String youtubeApiBaseUrl,
            int connectTimeoutMs,
            int readTimeoutMs
    ) {
        this(tokenUri, youtubeApiBaseUrl, DEFAULT_YOUTUBE_ANALYTICS_BASE_URL, connectTimeoutMs, readTimeoutMs);
    }

    public String resolvedTokenUri() {
        return tokenUri != null && !tokenUri.isBlank() ? tokenUri.trim() : DEFAULT_TOKEN_URI;
    }

    public String resolvedYoutubeApiBaseUrl() {
        return youtubeApiBaseUrl != null && !youtubeApiBaseUrl.isBlank()
                ? youtubeApiBaseUrl.trim()
                : DEFAULT_YOUTUBE_API_BASE_URL;
    }

    public String resolvedYoutubeAnalyticsBaseUrl() {
        return youtubeAnalyticsBaseUrl != null && !youtubeAnalyticsBaseUrl.isBlank()
                ? youtubeAnalyticsBaseUrl.trim()
                : DEFAULT_YOUTUBE_ANALYTICS_BASE_URL;
    }

    public int resolvedConnectTimeoutMs() {
        return connectTimeoutMs > 0 ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
    }

    public int resolvedReadTimeoutMs() {
        return readTimeoutMs > 0 ? readTimeoutMs : DEFAULT_READ_TIMEOUT_MS;
    }
}
