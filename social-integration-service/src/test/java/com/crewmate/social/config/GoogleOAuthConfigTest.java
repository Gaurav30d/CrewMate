package com.crewmate.social.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleOAuthConfigTest {

    @Test
    void rejectsNullOrMissingClientCredentialsAndRedirectUri() {
        assertThatThrownBy(() -> GoogleOAuthConfig.validate(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Google OAuth properties");

        assertThatThrownBy(() -> GoogleOAuthConfig.validate(
                new GoogleOAuthProperties("   ", "secret-value", "http://localhost:8085/callback")
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GOOGLE_CLIENT_ID")
                .hasMessageNotContaining("secret-value");

        assertThatThrownBy(() -> GoogleOAuthConfig.validate(
                new GoogleOAuthProperties("client-id", "  ", "http://localhost:8085/callback")
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GOOGLE_CLIENT_SECRET");

        assertThatThrownBy(() -> GoogleOAuthConfig.validate(
                new GoogleOAuthProperties("client-id", "secret-value", "")
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GOOGLE_REDIRECT_URI")
                .hasMessageNotContaining("secret-value");
    }

    @Test
    void rejectsInvalidOrRelativeRedirectUriWithoutExposingSecret() {
        assertThatThrownBy(() -> GoogleOAuthConfig.validate(
                new GoogleOAuthProperties("client-id", "super-secret-token", "not a valid uri")
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GOOGLE_REDIRECT_URI")
                .hasMessageNotContaining("super-secret-token");

        assertThatThrownBy(() -> GoogleOAuthConfig.validate(
                new GoogleOAuthProperties("client-id", "super-secret-token", "/api/integrations/youtube/oauth/callback")
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("http or https")
                .hasMessageNotContaining("super-secret-token");

        assertThatThrownBy(() -> GoogleOAuthConfig.validate(
                new GoogleOAuthProperties("client-id", "super-secret-token", "javascript:alert(1)")
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("http or https")
                .hasMessageNotContaining("super-secret-token");
    }

    @Test
    void acceptsValidConfiguration() {
        assertThatCode(() -> GoogleOAuthConfig.validate(
                new GoogleOAuthProperties(
                        "client-id-123",
                        "client-secret-123",
                        "http://localhost:8085/api/integrations/youtube/oauth/callback"
                )
        )).doesNotThrowAnyException();
    }
}
