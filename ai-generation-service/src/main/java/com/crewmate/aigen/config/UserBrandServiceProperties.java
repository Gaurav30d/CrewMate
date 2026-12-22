package com.crewmate.aigen.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for calling User & Brand Service REST APIs.
 */
@ConfigurationProperties(prefix = "crewmate.user-brand-service")
public record UserBrandServiceProperties(
        String baseUrl,
        int connectTimeoutMs,
        int readTimeoutMs,
        String internalSecret
) {
}
