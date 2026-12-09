package com.crewmate.notification.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtConfigTest {

    private final JwtConfig jwtConfig = new JwtConfig();

    @Test
    void jwtSecretKeyRejectsSecretShorterThan32Bytes() {
        JwtProperties shortSecretProps = new JwtProperties("too-short", "crewmate-auth-service");

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(shortSecretProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void jwtSecretKeyRejectsBlankSecret() {
        JwtProperties blankSecretProps = new JwtProperties("   ", "crewmate-auth-service");

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(blankSecretProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void jwtSecretKeyAcceptsValidSecret() {
        JwtProperties validProps = new JwtProperties(
                "12345678901234567890123456789012",
                "crewmate-auth-service"
        );

        assertThat(jwtConfig.jwtSecretKey(validProps).getAlgorithm()).isEqualTo("HmacSHA256");
    }
}
