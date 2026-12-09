package com.crewmate.notification.service;

import com.crewmate.notification.config.AuthClientProperties;
import com.crewmate.notification.dto.InternalUserEmailResponse;
import com.crewmate.notification.exception.InvalidEmailRecipientException;
import com.crewmate.notification.exception.PermanentEmailFailureException;
import com.crewmate.notification.exception.TransientEmailFailureException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.UUID;

/**
 * Internal HTTP client for resolving creator email addresses from Auth Service.
 */
@Service
@EnableConfigurationProperties(AuthClientProperties.class)
public class AuthUserEmailClient {

    public static final String INTERNAL_SECRET_HEADER = "X-Internal-Secret";

    private static final Logger log = LoggerFactory.getLogger(AuthUserEmailClient.class);

    private final RestClient restClient;
    private final AuthClientProperties properties;

    @Autowired
    public AuthUserEmailClient(AuthClientProperties properties) {
        this(createConfiguredRestClient(properties), properties);
    }

    /**
     * Allows tests to supply a {@link RestClient.Builder} bound to {@code MockRestServiceServer}
     * without replacing its mock request factory.
     */
    public AuthUserEmailClient(RestClient.Builder restClientBuilder, AuthClientProperties properties) {
        this(restClientBuilder.baseUrl(resolveBaseUrl(properties)).build(), properties);
    }

    private AuthUserEmailClient(RestClient restClient, AuthClientProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Resolves and validates the user's email address from Auth Service.
     *
     * @throws PermanentEmailFailureException if the user does not exist (404), request is 4xx (except auth), or returned email is invalid
     * @throws TransientEmailFailureException if Auth Service times out, is unreachable, returns 5xx, or internal secret is missing/rejected
     */
    public String fetchUserEmail(UUID userId) {
        if (userId == null) {
            throw new PermanentEmailFailureException("User ID is required for email lookup");
        }
        String secret = properties.internalSecret();
        if (secret == null || secret.isBlank()) {
            throw new TransientEmailFailureException("INTERNAL_SERVICE_SECRET is not configured for Auth Service lookup");
        }

        try {
            InternalUserEmailResponse response = restClient.get()
                    .uri("/api/internal/users/{userId}/email", userId)
                    .header(INTERNAL_SECRET_HEADER, secret)
                    .retrieve()
                    .body(InternalUserEmailResponse.class);

            if (response == null) {
                throw new TransientEmailFailureException("Auth Service returned empty email response for userId=" + userId);
            }
            return EmailAddressValidator.validateAndNormalize(response.email(), "Recipient");
        } catch (InvalidEmailRecipientException ex) {
            log.warn("Auth Service returned invalid email format for userId={}", userId);
            throw new PermanentEmailFailureException("Auth Service returned an invalid email address", ex);
        } catch (RestClientResponseException ex) {
            HttpStatusCode status = ex.getStatusCode();
            int code = status.value();
            if (code == 404 || code == 400 || code == 422) {
                log.warn("Permanent Auth Service lookup failure for userId={} status={}", userId, code);
                throw new PermanentEmailFailureException(
                        "Auth Service lookup failed permanently with status " + code,
                        ex
                );
            }
            log.warn("Transient Auth Service HTTP error for userId={} status={}", userId, code);
            throw new TransientEmailFailureException(
                    "Auth Service lookup failed transiently with status " + code,
                    ex
            );
        } catch (ResourceAccessException ex) {
            log.warn("Auth Service connection/timeout failure for userId={}: {}", userId, ex.getMessage());
            throw new TransientEmailFailureException("Auth Service connection or timeout failure", ex);
        } catch (RestClientException ex) {
            log.warn("Auth Service client error for userId={}: {}", userId, ex.getMessage());
            throw new TransientEmailFailureException("Auth Service client failure", ex);
        }
    }

    private static RestClient createConfiguredRestClient(AuthClientProperties properties) {
        int connectTimeoutMs = properties.connectTimeoutMs() > 0 ? properties.connectTimeoutMs() : 2000;
        int readTimeoutMs = properties.readTimeoutMs() > 0 ? properties.readTimeoutMs() : 3000;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        return RestClient.builder()
                .baseUrl(resolveBaseUrl(properties))
                .requestFactory(requestFactory)
                .build();
    }

    private static String resolveBaseUrl(AuthClientProperties properties) {
        return (properties.baseUrl() != null && !properties.baseUrl().isBlank())
                ? properties.baseUrl().trim()
                : "http://localhost:8080";
    }
}
