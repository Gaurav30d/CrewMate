package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidIdeationRequestException;
import com.crewmate.aigen.config.ContentServiceProperties;
import com.crewmate.aigen.dto.PagedIdeaVaultDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

/**
 * Authenticated HTTP client for retrieving a bounded page of existing Idea Vault entries
 * from Content Service ({@code GET /api/ideas}) by forwarding the creator's Bearer JWT.
 */
@Service
@EnableConfigurationProperties(ContentServiceProperties.class)
public class ContentIdeaClient {

    public static final int MIN_PAGE_SIZE = 1;
    public static final int MAX_PAGE_SIZE = 50;
    public static final int DEFAULT_PAGE = 0;

    private static final Logger log = LoggerFactory.getLogger(ContentIdeaClient.class);
    private static final String DEFAULT_BASE_URL = "http://localhost:8082";
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 2000;
    private static final int DEFAULT_READ_TIMEOUT_MS = 3000;

    private static final String SAFE_UPSTREAM_ERROR =
            "Failed to retrieve Idea Vault entries. Please try again later.";
    private static final String SAFE_UNAVAILABLE_ERROR =
            "Content service is temporarily unavailable. Please try again later.";

    private final RestClient restClient;

    @Autowired
    public ContentIdeaClient(ContentServiceProperties properties) {
        this(createConfiguredRestClient(properties));
    }

    /**
     * Allows unit tests to bind a {@link RestClient.Builder} to {@code MockRestServiceServer}.
     */
    public ContentIdeaClient(RestClient.Builder restClientBuilder, ContentServiceProperties properties) {
        this(restClientBuilder.baseUrl(resolveBaseUrl(properties)).build());
    }

    private ContentIdeaClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Retrieves up to {@link #MAX_PAGE_SIZE} most recent Idea Vault items for the authenticated creator.
     */
    public PagedIdeaVaultDto fetchRecentIdeas(String bearerToken) {
        return fetchRecentIdeas(bearerToken, MAX_PAGE_SIZE);
    }

    /**
     * Retrieves a single bounded page (1..50) of recent Idea Vault items for the authenticated creator.
     */
    public PagedIdeaVaultDto fetchRecentIdeas(String bearerToken, int size) {
        requireBearerToken(bearerToken);
        validatePageSize(size);

        PagedIdeaVaultDto response;
        try {
            response = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/ideas")
                            .queryParam("page", "{page}")
                            .queryParam("size", "{size}")
                            .build(DEFAULT_PAGE, size))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(PagedIdeaVaultDto.class);
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("Content Service ideas request failed status={}", statusCode);
            if (statusCode == 401) {
                throw new AiGenerationException(
                        HttpStatus.UNAUTHORIZED,
                        "Authentication is required or the token is invalid",
                        ex
                );
            }
            if (statusCode == 403) {
                throw new AiGenerationException(
                        HttpStatus.FORBIDDEN,
                        "Not authorized to access Idea Vault resources",
                        ex
                );
            }
            if (statusCode == 400) {
                throw new AiGenerationException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid Idea Vault request parameters",
                        ex
                );
            }
            if (statusCode == 429 || statusCode == 503) {
                throw new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, SAFE_UNAVAILABLE_ERROR, ex);
            }
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR, ex);
        } catch (ResourceAccessException ex) {
            log.warn("Content Service connection or timeout error during ideas fetch exceptionType={}",
                    ex.getClass().getSimpleName());
            throw new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, SAFE_UNAVAILABLE_ERROR, ex);
        } catch (RestClientException ex) {
            log.warn("Content Service client error during ideas fetch exceptionType={}",
                    ex.getClass().getSimpleName());
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR, ex);
        }

        if (response == null) {
            log.warn("Content Service returned null Idea Vault payload");
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR);
        }

        return new PagedIdeaVaultDto(
                response.content(),
                response.page(),
                response.size(),
                response.totalElements(),
                response.totalPages(),
                response.last()
        );
    }

    private static void requireBearerToken(String bearerToken) {
        if (!StringUtils.hasText(bearerToken)) {
            throw new AiGenerationException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required or the token is invalid"
            );
        }
    }

    private static void validatePageSize(int size) {
        if (size < MIN_PAGE_SIZE || size > MAX_PAGE_SIZE) {
            throw new InvalidIdeationRequestException(
                    "Idea Vault sample size must be between " + MIN_PAGE_SIZE + " and " + MAX_PAGE_SIZE
            );
        }
    }

    private static RestClient createConfiguredRestClient(ContentServiceProperties properties) {
        int connectTimeoutMs = properties != null && properties.connectTimeoutMs() > 0
                ? properties.connectTimeoutMs()
                : DEFAULT_CONNECT_TIMEOUT_MS;
        int readTimeoutMs = properties != null && properties.readTimeoutMs() > 0
                ? properties.readTimeoutMs()
                : DEFAULT_READ_TIMEOUT_MS;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        return RestClient.builder()
                .baseUrl(resolveBaseUrl(properties))
                .requestFactory(requestFactory)
                .build();
    }

    private static String resolveBaseUrl(ContentServiceProperties properties) {
        return (properties != null && StringUtils.hasText(properties.baseUrl()))
                ? properties.baseUrl().trim()
                : DEFAULT_BASE_URL;
    }
}
