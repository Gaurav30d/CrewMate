package com.crewmate.social.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Validates token encryption configuration at startup and ensures JWT_SECRET is not reused.
 */
@Configuration
@EnableConfigurationProperties({TokenEncryptionProperties.class, JwtProperties.class})
public class TokenEncryptionConfig {

    private static final int AES_256_KEY_BYTES = 32;

    private final TokenEncryptionProperties encryptionProperties;
    private final JwtProperties jwtProperties;

    public TokenEncryptionConfig(
            TokenEncryptionProperties encryptionProperties,
            JwtProperties jwtProperties
    ) {
        this.encryptionProperties = encryptionProperties;
        this.jwtProperties = jwtProperties;
    }

    @PostConstruct
    void validateKeySeparation() {
        String encodedKey = encryptionProperties != null ? encryptionProperties.key() : null;
        if (encodedKey == null || encodedKey.isBlank()) {
            throw new IllegalStateException(
                    "Token encryption key must be configured via SOCIAL_TOKEN_ENCRYPTION_KEY"
            );
        }

        byte[] decodedKey;
        try {
            decodedKey = Base64.getDecoder().decode(encodedKey.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Token encryption key must be valid Base64", ex);
        }

        if (decodedKey.length != AES_256_KEY_BYTES) {
            throw new IllegalStateException(
                    "Token encryption key must decode to 256 bits (32 bytes)"
            );
        }

        String jwtSecret = jwtProperties != null ? jwtProperties.secret() : null;
        if (jwtSecret != null && !jwtSecret.isBlank()) {
            byte[] jwtBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
            if (encodedKey.trim().equals(jwtSecret.trim()) || MessageDigest.isEqual(decodedKey, jwtBytes)) {
                throw new IllegalStateException(
                        "SOCIAL_TOKEN_ENCRYPTION_KEY must be distinct from JWT_SECRET"
                );
            }
        }
    }
}
