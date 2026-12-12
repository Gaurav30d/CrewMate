package com.crewmate.social.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for AES-256-GCM encryption of OAuth tokens at rest.
 */
@ConfigurationProperties(prefix = "crewmate.social.encryption")
public record TokenEncryptionProperties(
        String key
) {
}
