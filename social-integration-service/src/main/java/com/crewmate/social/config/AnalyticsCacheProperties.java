package com.crewmate.social.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Controls the Redis cache in front of YouTube analytics.
 */
@ConfigurationProperties(prefix = "crewmate.social.analytics-cache")
public record AnalyticsCacheProperties(
        boolean enabled,
        Duration ttl
) {
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(15);

    public AnalyticsCacheProperties {
        ttl = ttl != null ? ttl : DEFAULT_TTL;
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("crewmate.social.analytics-cache.ttl must be positive");
        }
    }
}
