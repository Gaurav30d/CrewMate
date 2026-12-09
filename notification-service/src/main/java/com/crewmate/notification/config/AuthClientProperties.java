package com.crewmate.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for calling internal Auth Service endpoints.
 */
@ConfigurationProperties(prefix = "crewmate.auth-client")
public record AuthClientProperties(
        String baseUrl,
        String internalSecret,
        int connectTimeoutMs,
        int readTimeoutMs
) {
}
