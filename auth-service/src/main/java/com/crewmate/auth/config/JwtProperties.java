package com.crewmate.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for JWT signing and validation.
 */
@ConfigurationProperties(prefix = "crewmate.jwt")
public record JwtProperties(
        String secret,
        String issuer,
        Long accessTokenExpirationSeconds
) {
}
