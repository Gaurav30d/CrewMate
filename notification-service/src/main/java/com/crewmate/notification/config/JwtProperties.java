package com.crewmate.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for validating HS256 JWT tokens issued by auth-service.
 */
@ConfigurationProperties(prefix = "crewmate.jwt")
public record JwtProperties(
        String secret,
        String issuer
) {
}
