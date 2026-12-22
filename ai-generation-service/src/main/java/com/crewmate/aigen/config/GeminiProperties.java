package com.crewmate.aigen.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Transport settings for the Gemini client that Spring AI does not expose as properties.
 *
 * @param timeout     total time budget for one generation, shared by all of its attempts
 * @param maxAttempts attempts per generation, including the first, for rate limits and server errors
 * @param baseUrl     optional endpoint override for a proxy or stub; blank uses Google's endpoint
 */
@ConfigurationProperties(prefix = "crewmate.gemini")
public record GeminiProperties(
        Duration timeout,
        Integer maxAttempts,
        String baseUrl
) {
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(45);
    private static final int DEFAULT_MAX_ATTEMPTS = 2;

    public GeminiProperties {
        timeout = timeout != null ? timeout : DEFAULT_TIMEOUT;
        if (timeout.toMillis() <= 0) {
            throw new IllegalArgumentException("crewmate.gemini.timeout must be positive");
        }
        maxAttempts = maxAttempts != null ? maxAttempts : DEFAULT_MAX_ATTEMPTS;
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("crewmate.gemini.max-attempts must be at least 1");
        }
    }
}
