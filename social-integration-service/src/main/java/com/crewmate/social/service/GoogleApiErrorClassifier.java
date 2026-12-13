package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/**
 * Shared HTTP client factory and sanitized Google error-classification helpers for YouTube API clients.
 */
final class GoogleApiErrorClassifier {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final Set<String> QUOTA_ERROR_REASONS = Set.of(
            "quotaexceeded",
            "dailylimitexceeded",
            "ratelimitexceeded",
            "userratelimitexceeded"
    );

    private GoogleApiErrorClassifier() {
    }

    static RestClient createRestClient(GoogleApiProperties apiProperties, String baseUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(apiProperties.resolvedConnectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(apiProperties.resolvedReadTimeoutMs()));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * Inspects a Google HTTP 403 error JSON payload internally to distinguish temporary quota/rate-limit
     * exhaustion from genuine permission failures, without logging or exposing raw upstream bodies.
     */
    static boolean isQuotaOrRateLimit403(RestClientResponseException ex) {
        try {
            String responseBody = ex.getResponseBodyAsString();
            if (responseBody == null || responseBody.isBlank()) {
                return false;
            }
            JsonNode root = JSON_MAPPER.readTree(responseBody);
            JsonNode errorNode = root.path("error");
            if (errorNode.isMissingNode() || errorNode.isNull()) {
                return false;
            }
            String statusText = errorNode.path("status").asString("");
            if ("RESOURCE_EXHAUSTED".equalsIgnoreCase(statusText)) {
                return true;
            }
            JsonNode errorsArray = errorNode.path("errors");
            if (errorsArray.isArray()) {
                for (JsonNode entry : errorsArray) {
                    String reason = entry.path("reason").asString("");
                    if (!reason.isBlank() && QUOTA_ERROR_REASONS.contains(reason.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Exception exParse) {
            return false;
        }
    }
}
