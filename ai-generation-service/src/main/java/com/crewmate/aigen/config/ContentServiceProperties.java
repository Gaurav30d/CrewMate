package com.crewmate.aigen.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for calling Content Service REST APIs.
 */
@ConfigurationProperties(prefix = "crewmate.content-service")
public record ContentServiceProperties(
        String baseUrl,
        int connectTimeoutMs,
        int readTimeoutMs
) {
}
