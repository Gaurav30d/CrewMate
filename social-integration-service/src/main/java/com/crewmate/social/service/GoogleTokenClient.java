package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import com.crewmate.social.config.GoogleOAuthConfig;
import com.crewmate.social.config.GoogleOAuthProperties;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Exchanges Google OAuth 2.0 authorization codes for access and refresh tokens.
 */
@Service
public class GoogleTokenClient {

    private static final Logger log = LoggerFactory.getLogger(GoogleTokenClient.class);
    private static final String SAFE_EXCHANGE_ERROR_MESSAGE =
            "Failed to exchange Google authorization code";
    private static final String SAFE_REFRESH_ERROR_MESSAGE =
            "Failed to refresh YouTube account details";

    private final RestClient restClient;
    private final GoogleOAuthProperties oauthProperties;
    private final String tokenUri;
    private final Clock clock;

    @Autowired
    public GoogleTokenClient(
            GoogleOAuthProperties oauthProperties,
            GoogleApiProperties apiProperties,
            Clock clock
    ) {
        this(createConfiguredRestClient(apiProperties), oauthProperties, apiProperties.resolvedTokenUri(), clock);
    }

    /**
     * Package/test constructor allowing {@link RestClient.Builder} to bind to {@code MockRestServiceServer}.
     */
    public GoogleTokenClient(
            RestClient.Builder restClientBuilder,
            GoogleOAuthProperties oauthProperties,
            GoogleApiProperties apiProperties,
            Clock clock
    ) {
        this(restClientBuilder.build(), oauthProperties, apiProperties.resolvedTokenUri(), clock);
    }

    private GoogleTokenClient(
            RestClient restClient,
            GoogleOAuthProperties oauthProperties,
            String tokenUri,
            Clock clock
    ) {
        this.restClient = restClient;
        this.oauthProperties = oauthProperties;
        this.tokenUri = tokenUri;
        this.clock = clock;
    }

    /**
     * Performs a server-to-server authorization_code exchange with PKCE verification.
     */
    public GoogleTokenResult exchangeAuthorizationCode(String authorizationCode, String codeVerifier) {
        if (authorizationCode == null || authorizationCode.isBlank()) {
            throw new OAuthCallbackException(HttpStatus.BAD_REQUEST, "Authorization code is required");
        }
        if (codeVerifier == null || codeVerifier.isBlank()) {
            throw new OAuthCallbackException(HttpStatus.BAD_REQUEST, "PKCE verifier is required");
        }
        GoogleOAuthConfig.requireConfigured(oauthProperties);

        MultiValueMap<String, String> formBody = new LinkedMultiValueMap<>();
        formBody.add("code", authorizationCode);
        formBody.add("client_id", oauthProperties.clientId().trim());
        formBody.add("client_secret", oauthProperties.clientSecret().trim());
        formBody.add("redirect_uri", oauthProperties.redirectUri().trim());
        formBody.add("grant_type", "authorization_code");
        formBody.add("code_verifier", codeVerifier);

        return executeTokenRequest(formBody, false, SAFE_EXCHANGE_ERROR_MESSAGE);
    }

    /**
     * Exchanges a stored Google OAuth refresh token for a fresh access token.
     *
     * @throws GoogleAuthorizationRevokedException when Google rejects the refresh token (HTTP 400/401)
     * @throws SocialIntegrationException          when Google is unavailable, times out, or returns invalid data
     */
    public GoogleTokenResult refreshAccessToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new GoogleAuthorizationRevokedException();
        }
        GoogleOAuthConfig.requireConfigured(oauthProperties);

        MultiValueMap<String, String> formBody = new LinkedMultiValueMap<>();
        formBody.add("refresh_token", refreshToken);
        formBody.add("client_id", oauthProperties.clientId().trim());
        formBody.add("client_secret", oauthProperties.clientSecret().trim());
        formBody.add("grant_type", "refresh_token");

        return executeTokenRequest(formBody, true, SAFE_REFRESH_ERROR_MESSAGE);
    }

    private GoogleTokenResult executeTokenRequest(
            MultiValueMap<String, String> formBody,
            boolean refreshFlow,
            String safeFailureMessage
    ) {
        try {
            GoogleTokenResponse response = restClient.post()
                    .uri(tokenUri)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(formBody)
                    .retrieve()
                    .body(GoogleTokenResponse.class);

            if (response == null
                    || response.accessToken() == null
                    || response.accessToken().isBlank()
                    || response.expiresIn() == null
                    || response.expiresIn() <= 0) {
                log.warn("Google token endpoint returned incomplete or malformed payload");
                throw buildProviderFailure(refreshFlow, safeFailureMessage, null);
            }

            Instant expiresAt = Instant.now(clock).plusSeconds(response.expiresIn());
            String refreshToken = response.refreshToken() != null && !response.refreshToken().isBlank()
                    ? response.refreshToken()
                    : null;
            String grantedScopes = response.scope() != null ? response.scope().trim() : "";
            String tokenType = response.tokenType() != null && !response.tokenType().isBlank()
                    ? response.tokenType().trim()
                    : "Bearer";

            return new GoogleTokenResult(
                    response.accessToken(),
                    refreshToken,
                    expiresAt,
                    grantedScopes,
                    tokenType
            );
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("Google token endpoint returned HTTP error status={} refreshFlow={}", statusCode, refreshFlow);
            if (refreshFlow && (statusCode == 400 || statusCode == 401)) {
                throw new GoogleAuthorizationRevokedException(ex);
            }
            throw buildProviderFailure(refreshFlow, safeFailureMessage, ex);
        } catch (ResourceAccessException ex) {
            log.warn("Google token endpoint connection or timeout error exceptionType={}",
                    ex.getClass().getSimpleName());
            throw buildProviderFailure(refreshFlow, safeFailureMessage, ex);
        } catch (RestClientException ex) {
            log.warn("Google token endpoint client failure exceptionType={}", ex.getClass().getSimpleName());
            throw buildProviderFailure(refreshFlow, safeFailureMessage, ex);
        }
    }

    private RuntimeException buildProviderFailure(boolean refreshFlow, String message, Throwable cause) {
        if (refreshFlow) {
            return new SocialIntegrationException(HttpStatus.BAD_GATEWAY, message, cause);
        }
        return new OAuthCallbackException(HttpStatus.BAD_GATEWAY, message, cause);
    }

    private static RestClient createConfiguredRestClient(GoogleApiProperties apiProperties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(apiProperties.resolvedConnectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(apiProperties.resolvedReadTimeoutMs()));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    private record GoogleTokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") Long expiresIn,
            @JsonProperty("refresh_token") String refreshToken,
            @JsonProperty("scope") String scope,
            @JsonProperty("token_type") String tokenType
    ) {
    }
}
