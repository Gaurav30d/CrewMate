package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.config.ContentServiceProperties;
import com.crewmate.aigen.dto.LibrarySourceItemDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.UUID;

/**
 * HTTP client for retrieving user-owned Content Library items from Content Service.
 */
@Service
@EnableConfigurationProperties(ContentServiceProperties.class)
public class ContentLibraryClient {

    private static final Logger log = LoggerFactory.getLogger(ContentLibraryClient.class);
    private static final String DEFAULT_BASE_URL = "http://localhost:8082";
    private static final String SAFE_UPSTREAM_ERROR_MESSAGE =
            "Failed to retrieve content library item. Please try again later.";

    private final RestClient restClient;

    @Autowired
    public ContentLibraryClient(ContentServiceProperties properties) {
        this(createConfiguredRestClient(properties));
    }

    /**
     * Allows unit tests to bind a {@link RestClient.Builder} to {@code MockRestServiceServer}.
     */
    public ContentLibraryClient(RestClient.Builder restClientBuilder, ContentServiceProperties properties) {
        this(restClientBuilder.baseUrl(resolveBaseUrl(properties)).build());
    }

    private ContentLibraryClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Fetches a saved library item scoped to the caller by forwarding their Bearer JWT.
     *
     * @throws ResourceNotFoundException when Content Service returns 404 (missing or owned by another user)
     * @throws AiGenerationException     when Content Service returns auth/server errors, times out, or returns invalid data
     */
    public LibrarySourceItemDto fetchLibraryItem(UUID libraryItemId, String bearerToken) {
        if (libraryItemId == null) {
            throw new ResourceNotFoundException("Content library item not found");
        }
        if (bearerToken == null || bearerToken.isBlank()) {
            throw new AiGenerationException(SAFE_UPSTREAM_ERROR_MESSAGE);
        }

        try {
            LibrarySourceItemDto item = restClient.get()
                    .uri("/api/library/{libraryItemId}", libraryItemId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .retrieve()
                    .body(LibrarySourceItemDto.class);

            if (item == null || item.content() == null || item.content().isBlank()) {
                log.warn("Content Service returned empty content for itemId={}", libraryItemId);
                throw new AiGenerationException(SAFE_UPSTREAM_ERROR_MESSAGE);
            }
            return item;
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            if (statusCode == 404) {
                log.warn("Content library item not found itemId={}", libraryItemId);
                throw new ResourceNotFoundException("Content library item not found");
            }
            log.warn("Content Service lookup failed for itemId={} status={}", libraryItemId, statusCode);
            throw new AiGenerationException(SAFE_UPSTREAM_ERROR_MESSAGE, ex);
        } catch (ResourceAccessException ex) {
            log.warn("Content Service connection or timeout error for itemId={} exceptionType={}",
                    libraryItemId, ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_UPSTREAM_ERROR_MESSAGE, ex);
        } catch (RestClientException ex) {
            log.warn("Content Service client error for itemId={} exceptionType={}",
                    libraryItemId, ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_UPSTREAM_ERROR_MESSAGE, ex);
        }
    }

    private static RestClient createConfiguredRestClient(ContentServiceProperties properties) {
        int connectTimeoutMs = properties != null && properties.connectTimeoutMs() > 0
                ? properties.connectTimeoutMs()
                : 2000;
        int readTimeoutMs = properties != null && properties.readTimeoutMs() > 0
                ? properties.readTimeoutMs()
                : 3000;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        return RestClient.builder()
                .baseUrl(resolveBaseUrl(properties))
                .requestFactory(requestFactory)
                .build();
    }

    private static String resolveBaseUrl(ContentServiceProperties properties) {
        return (properties != null && properties.baseUrl() != null && !properties.baseUrl().isBlank())
                ? properties.baseUrl().trim()
                : DEFAULT_BASE_URL;
    }
}
