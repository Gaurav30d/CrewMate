package com.crewmate.aigen.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for calling Social Integration Service REST APIs.
 */
@ConfigurationProperties(prefix = "crewmate.social-service")
public record SocialServiceProperties(
        String baseUrl,
        int connectTimeoutMs,
        int readTimeoutMs
) {
}
