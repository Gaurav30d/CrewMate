package com.crewmate.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for authenticating internal service-to-service requests.
 */
@ConfigurationProperties(prefix = "crewmate.internal")
public record InternalAuthProperties(
        String secret
) {
}
