package com.crewmate.social.config;

import com.crewmate.social.exception.SocialIntegrationException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleOAuthConfigTest {

    @Test
    void allowsStartupWhenGoogleOAuthCredentialsAreBlankOrPartialAndRejectsRuntimeCallsWith503() {
        GoogleOAuthProperties allBlank = new GoogleOAuthProperties("", "", "");
        GoogleOAuthProperties composeDefaultRedirectOnly = new GoogleOAuthProperties(
                "   ",
                "",
                "http://localhost:8090/api/integrations/youtube/oauth/callback"
        );
        GoogleOAuthProperties missingSecret = new GoogleOAuthProperties(
                "client-id",
                "  ",
                "http://localhost:8085/callback"
        );
        GoogleOAuthProperties missingRedirect = new GoogleOAuthProperties("client-id", "secret-value", "");

        assertThatCode(() -> GoogleOAuthConfig.validate(allBlank)).doesNotThrowAnyException();
        assertThatCode(() -> GoogleOAuthConfig.validate(composeDefaultRedirectOnly)).doesNotThrowAnyException();
        assertThatCode(() -> GoogleOAuthConfig.validate(missingSecret)).doesNotThrowAnyException();
        assertThatCode(() -> GoogleOAuthConfig.validate(missingRedirect)).doesNotThrowAnyException();

        assertThat(allBlank.isConfigured()).isFalse();
        assertThat(composeDefaultRedirectOnly.isConfigured()).isFalse();
        assertThat(missingSecret.isConfigured()).isFalse();
        assertThat(missingRedirect.isConfigured()).isFalse();

        for (GoogleOAuthProperties unconfigured : new GoogleOAuthProperties[]{
                null, allBlank, composeDefaultRedirectOnly, missingSecret, missingRedirect
        }) {
            assertThatThrownBy(() -> GoogleOAuthConfig.requireConfigured(unconfigured))
                    .isInstanceOf(SocialIntegrationException.class)
                    .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                    .hasMessage(GoogleOAuthConfig.OAUTH_UNCONFIGURED_MESSAGE)
                    .hasMessageNotContaining("secret-value");
        }
    }

    @Test
    void rejectsNullPropertiesAtStartup() {
        assertThatThrownBy(() -> GoogleOAuthConfig.validate(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Google OAuth properties");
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
        GoogleOAuthProperties valid = new GoogleOAuthProperties(
                "client-id-123",
                "client-secret-123",
                "http://localhost:8085/api/integrations/youtube/oauth/callback"
        );
        assertThat(valid.isConfigured()).isTrue();
        assertThatCode(() -> GoogleOAuthConfig.validate(valid)).doesNotThrowAnyException();
        assertThatCode(() -> GoogleOAuthConfig.requireConfigured(valid)).doesNotThrowAnyException();
    }
}
