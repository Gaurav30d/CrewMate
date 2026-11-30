package com.crewmate.auth.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtConfigTest {

    private final JwtConfig jwtConfig = new JwtConfig();

    @Test
    void jwtSecretKeyRejectsSecretShorterThan32Bytes() {
        JwtProperties shortSecretProps = new JwtProperties(
                "too-short-secret",
                "crewmate-auth-service",
                900L
        );

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(shortSecretProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void jwtSecretKeyRejectsBlankSecret() {
        JwtProperties blankSecretProps = new JwtProperties(
                "   ",
                "crewmate-auth-service",
                900L
        );

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(blankSecretProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void jwtSecretKeyAccepts32ByteSecret() {
        JwtProperties validProps = new JwtProperties(
                "12345678901234567890123456789012",
                "crewmate-auth-service",
                900L
        );

        assertThat(jwtConfig.jwtSecretKey(validProps).getAlgorithm()).isEqualTo("HmacSHA256");
    }
}
