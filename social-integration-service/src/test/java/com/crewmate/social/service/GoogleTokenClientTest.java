package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import com.crewmate.social.config.GoogleOAuthProperties;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.exception.SocialIntegrationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleTokenClientTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-12T18:00:00Z");

    private MockRestServiceServer mockServer;
    private GoogleTokenClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        GoogleOAuthProperties oauthProps = new GoogleOAuthProperties(
                "test-client-id",
                "super-secret-client-secret",
                "http://localhost:8085/api/integrations/youtube/oauth/callback"
        );
        GoogleApiProperties apiProps = new GoogleApiProperties(
                "https://oauth2.googleapis.com/token",
                "https://www.googleapis.com",
                1000,
                1000
        );
        client = new GoogleTokenClient(builder, oauthProps, apiProps, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    void exchangesAuthorizationCodeWithPkceAndParsesTokenResponse() {
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(containsString("code=auth-code-123")))
                .andExpect(content().string(containsString("client_id=test-client-id")))
                .andExpect(content().string(containsString("client_secret=super-secret-client-secret")))
                .andExpect(content().string(containsString("grant_type=authorization_code")))
                .andExpect(content().string(containsString("code_verifier=pkce-verifier-xyz")))
                .andRespond(withSuccess("""
                        {
                          "access_token": "ya29.access-token-value",
                          "expires_in": 3600,
                          "refresh_token": "1//refresh-token-value",
                          "scope": "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly",
                          "token_type": "Bearer"
                        }
                        """, MediaType.APPLICATION_JSON));

        GoogleTokenResult result = client.exchangeAuthorizationCode("auth-code-123", "pkce-verifier-xyz");

        assertThat(result.accessToken()).isEqualTo("ya29.access-token-value");
        assertThat(result.refreshToken()).isEqualTo("1//refresh-token-value");
        assertThat(result.expiresAt()).isEqualTo(FIXED_NOW.plusSeconds(3600));
        assertThat(result.grantedScopes()).contains("youtube.readonly", "yt-analytics.readonly");
        assertThat(result.tokenType()).isEqualTo("Bearer");
        mockServer.verify();
    }

    @Test
    void allowsAbsentRefreshTokenWhenOmittedByGoogle() {
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withSuccess("""
                        {
                          "access_token": "ya29.access-token-only",
                          "expires_in": 3599,
                          "scope": "https://www.googleapis.com/auth/youtube.readonly",
                          "token_type": "Bearer"
                        }
                        """, MediaType.APPLICATION_JSON));

        GoogleTokenResult result = client.exchangeAuthorizationCode("auth-code-123", "pkce-verifier-xyz");

        assertThat(result.accessToken()).isEqualTo("ya29.access-token-only");
        assertThat(result.refreshToken()).isNull();
        assertThat(result.expiresAt()).isEqualTo(FIXED_NOW.plusSeconds(3599));
        mockServer.verify();
    }

    @Test
    void mapsInvalidGrantOrBadPkceAndServerErrorsToSanitizedBadGateway() {
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"error": "invalid_grant", "error_description": "Invalid code verifier super-secret"}
                                """));

        assertThatThrownBy(() -> client.exchangeAuthorizationCode("bad-code", "wrong-verifier"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> {
                    OAuthCallbackException callbackEx = (OAuthCallbackException) ex;
                    assertThat(callbackEx.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(callbackEx.getMessage()).doesNotContain("invalid_grant", "super-secret", "wrong-verifier");
                });
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("upstream stack trace"));

        assertThatThrownBy(() -> client.exchangeAuthorizationCode("auth-code", "pkce-verifier"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> {
                    OAuthCallbackException callbackEx = (OAuthCallbackException) ex;
                    assertThat(callbackEx.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(callbackEx.getMessage()).doesNotContain("upstream stack trace");
                });
        mockServer.verify();
    }

    @Test
    void handlesTimeoutsAndMalformedTokenResponsesSafely() {
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(request -> {
                    throw new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout"));
                });

        assertThatThrownBy(() -> client.exchangeAuthorizationCode("auth-code", "pkce-verifier"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> assertThat(((OAuthCallbackException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withSuccess("""
                        {"expires_in": 3600}
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.exchangeAuthorizationCode("auth-code", "pkce-verifier"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> assertThat(((OAuthCallbackException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();
    }

    @Test
    void refreshesAccessTokenSuccessfullyAndDistinguishesRevokedVsTransientErrors() {
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(containsString("refresh_token=1%2F%2Fstored-refresh")))
                .andExpect(content().string(containsString("grant_type=refresh_token")))
                .andRespond(withSuccess("""
                        {
                          "access_token": "ya29.refreshed-access",
                          "expires_in": 3600,
                          "scope": "https://www.googleapis.com/auth/youtube.readonly",
                          "token_type": "Bearer"
                        }
                        """, MediaType.APPLICATION_JSON));

        GoogleTokenResult refreshed = client.refreshAccessToken("1//stored-refresh");
        assertThat(refreshed.accessToken()).isEqualTo("ya29.refreshed-access");
        assertThat(refreshed.refreshToken()).isNull();
        assertThat(refreshed.expiresAt()).isEqualTo(FIXED_NOW.plusSeconds(3600));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\"}"));

        assertThatThrownBy(() -> client.refreshAccessToken("1//revoked-refresh"))
                .isInstanceOf(GoogleAuthorizationRevokedException.class)
                .hasMessage(GoogleAuthorizationRevokedException.DEFAULT_MESSAGE);
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("temporarily down"));

        assertThatThrownBy(() -> client.refreshAccessToken("1//stored-refresh"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();
    }

    @Test
    void returnsServiceUnavailableWithoutCallingGoogleWhenOAuthCredentialsAreMissing() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer unconfiguredServer = MockRestServiceServer.bindTo(builder).build();
        GoogleTokenClient unconfiguredClient = new GoogleTokenClient(
                builder,
                new GoogleOAuthProperties("", "", ""),
                new GoogleApiProperties("https://oauth2.googleapis.com/token", "https://www.googleapis.com", 1000, 1000),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );

        assertThatThrownBy(() -> unconfiguredClient.exchangeAuthorizationCode("auth-code", "verifier"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> unconfiguredClient.refreshAccessToken("1//stored-refresh"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        unconfiguredServer.verify();
    }
}
