package com.crewmate.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties controlling outbound email notifications.
 */
@ConfigurationProperties(prefix = "crewmate.email")
public record EmailProperties(
        boolean enabled,
        String from
) {
}
