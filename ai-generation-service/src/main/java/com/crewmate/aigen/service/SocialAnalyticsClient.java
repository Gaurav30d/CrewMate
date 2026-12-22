package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidAnalyticsRequestException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.config.SocialServiceProperties;
import com.crewmate.aigen.dto.MonthlyChannelAnalyticsComparisonDto;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;
import com.crewmate.aigen.dto.SocialAccountDto;
import com.crewmate.aigen.dto.YouTubeChannelAnalyticsDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Authenticated HTTP client for retrieving creator-owned YouTube channel and video analytics
 * from Social Integration Service by forwarding the caller's Bearer JWT.
 */
@Service
@EnableConfigurationProperties(SocialServiceProperties.class)
public class SocialAnalyticsClient {

    private static final Logger log = LoggerFactory.getLogger(SocialAnalyticsClient.class);
    private static final String DEFAULT_BASE_URL = "http://localhost:8085";
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 3000;
    private static final int DEFAULT_READ_TIMEOUT_MS = 12000;
    private static final int DEFAULT_VIDEO_PAGE_SIZE = 10;
    private static final int MIN_VIDEO_PAGE_SIZE = 1;
    private static final int MAX_VIDEO_PAGE_SIZE = 10;
    private static final long MAX_INCLUSIVE_RANGE_DAYS = 365L;

    private static final String SAFE_UPSTREAM_ERROR =
            "Failed to retrieve YouTube analytics. Please try again later.";
    private static final String SAFE_UNAVAILABLE_ERROR =
            "YouTube analytics service is temporarily unavailable. Please try again later.";

    private final RestClient restClient;

    @Autowired
    public SocialAnalyticsClient(SocialServiceProperties properties) {
        this(createConfiguredRestClient(properties));
    }

    /**
     * Allows unit tests to bind a {@link RestClient.Builder} to {@code MockRestServiceServer}.
     */
    public SocialAnalyticsClient(RestClient.Builder restClientBuilder, SocialServiceProperties properties) {
        this(restClientBuilder.baseUrl(resolveBaseUrl(properties)).build());
    }

    private SocialAnalyticsClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Retrieves channel-level aggregate and daily YouTube analytics for an owned connected account.
     */
    public YouTubeChannelAnalyticsDto fetchChannelAnalytics(
            UUID accountId,
            LocalDate startDate,
            LocalDate endDate,
            String bearerToken
    ) {
        requireAccountId(accountId);
        validateDateRange(startDate, endDate);
        requireBearerToken(bearerToken);

        YouTubeChannelAnalyticsDto response = executeGet(
                accountId,
                bearerToken,
                uriBuilder -> uriBuilder
                        .path("/api/integrations/accounts/{accountId}/analytics/channel")
                        .queryParam("startDate", "{startDate}")
                        .queryParam("endDate", "{endDate}")
                        .build(accountId, startDate.toString(), endDate.toString()),
                YouTubeChannelAnalyticsDto.class
        );

        if (response == null || response.summary() == null) {
            log.warn("Social Integration Service returned empty channel analytics for accountId={}", accountId);
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR);
        }

        return new YouTubeChannelAnalyticsDto(
                response.accountId(),
                response.channelId(),
                response.channelName(),
                response.startDate(),
                response.endDate(),
                response.summary(),
                response.dailyMetrics() != null
                        ? response.dailyMetrics().stream().filter(Objects::nonNull).toList()
                        : List.of()
        );
    }

    /**
     * Retrieves connected social account metadata for an owned connected account.
     */
    public SocialAccountDto fetchAccount(UUID accountId, String bearerToken) {
        requireAccountId(accountId);
        requireBearerToken(bearerToken);

        SocialAccountDto response = executeGet(
                accountId,
                bearerToken,
                uriBuilder -> uriBuilder
                        .path("/api/integrations/accounts/{accountId}")
                        .build(accountId),
                SocialAccountDto.class
        );

        if (response == null || response.accountId() == null) {
            log.warn("Social Integration Service returned empty social account for accountId={}", accountId);
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR);
        }

        return new SocialAccountDto(
                response.accountId(),
                response.platform(),
                response.externalAccountId(),
                response.externalAccountName(),
                response.externalAccountUrl(),
                response.connectionStatus(),
                response.grantedScopes() != null
                        ? response.grantedScopes().stream().filter(Objects::nonNull).toList()
                        : List.of(),
                response.tokenExpiresAt(),
                response.createdAt(),
                response.updatedAt()
        );
    }

    /**
     * Retrieves a single sampled page of uploaded videos paired with reporting-window analytics.
     */
    public YouTubeVideoAnalyticsPageDto fetchVideoAnalytics(
            UUID accountId,
            LocalDate startDate,
            LocalDate endDate,
            Integer size,
            String bearerToken
    ) {
        return fetchVideoAnalytics(accountId, startDate, endDate, null, size, bearerToken);
    }

    /**
     * Retrieves a cursor-paginated page of uploaded videos paired with reporting-window analytics.
     */
    public YouTubeVideoAnalyticsPageDto fetchVideoAnalytics(
            UUID accountId,
            LocalDate startDate,
            LocalDate endDate,
            String pageToken,
            Integer size,
            String bearerToken
    ) {
        requireAccountId(accountId);
        validateDateRange(startDate, endDate);
        int resolvedSize = validatePageSize(size);
        String normalizedPageToken = pageToken != null && !pageToken.isBlank() ? pageToken.trim() : null;
        requireBearerToken(bearerToken);

        Map<String, Object> uriVars = new HashMap<>();
        uriVars.put("accountId", accountId);
        uriVars.put("startDate", startDate.toString());
        uriVars.put("endDate", endDate.toString());
        uriVars.put("size", resolvedSize);
        if (normalizedPageToken != null) {
            uriVars.put("pageToken", normalizedPageToken);
        }

        YouTubeVideoAnalyticsPageDto response = executeGet(
                accountId,
                bearerToken,
                uriBuilder -> {
                    uriBuilder
                            .path("/api/integrations/accounts/{accountId}/analytics/videos")
                            .queryParam("startDate", "{startDate}")
                            .queryParam("endDate", "{endDate}")
                            .queryParam("size", "{size}");
                    if (normalizedPageToken != null) {
                        uriBuilder.queryParam("pageToken", "{pageToken}");
                    }
                    return uriBuilder.build(uriVars);
                },
                YouTubeVideoAnalyticsPageDto.class
        );

        if (response == null) {
            log.warn("Social Integration Service returned null video analytics for accountId={}", accountId);
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR);
        }

        return new YouTubeVideoAnalyticsPageDto(
                response.items() != null
                        ? response.items().stream().filter(Objects::nonNull).toList()
                        : List.of(),
                response.nextPageToken(),
                response.prevPageToken(),
                response.totalResults(),
                response.startDate(),
                response.endDate()
        );
    }

    /**
     * Retrieves channel analytics for both the target monthly window and its equivalent previous-month
     * comparison window.
     */
    public MonthlyChannelAnalyticsComparisonDto fetchChannelAnalyticsComparison(
            UUID accountId,
            MonthlyComparisonWindow window,
            String bearerToken
    ) {
        requireAccountId(accountId);
        Objects.requireNonNull(window, "Monthly comparison window is required");
        validateDateRange(window.currentStartDate(), window.currentEndDate());
        validateDateRange(window.previousStartDate(), window.previousEndDate());
        requireBearerToken(bearerToken);

        YouTubeChannelAnalyticsDto current = fetchChannelAnalytics(
                accountId,
                window.currentStartDate(),
                window.currentEndDate(),
                bearerToken
        );
        YouTubeChannelAnalyticsDto previous = fetchChannelAnalytics(
                accountId,
                window.previousStartDate(),
                window.previousEndDate(),
                bearerToken
        );

        return new MonthlyChannelAnalyticsComparisonDto(window, current, previous);
    }

    private <T> T executeGet(
            UUID accountId,
            String bearerToken,
            Function<org.springframework.web.util.UriBuilder, URI> uriFunction,
            Class<T> responseType
    ) {
        try {
            return restClient.get()
                    .uri(uriFunction)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(responseType);
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("Social Integration Service analytics request failed accountId={} status={}",
                    accountId, statusCode);
            if (statusCode == 404) {
                throw new ResourceNotFoundException("Connected social account was not found");
            }
            if (statusCode == 400) {
                throw new AiGenerationException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid analytics request parameters",
                        ex
                );
            }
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
                        "Connected YouTube account does not have the required YouTube permissions",
                        ex
                );
            }
            if (statusCode == 409) {
                throw new AiGenerationException(
                        HttpStatus.CONFLICT,
                        "Connected YouTube account is disconnected or requires reauthorization",
                        ex
                );
            }
            if (statusCode == 429 || statusCode == 503) {
                throw new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, SAFE_UNAVAILABLE_ERROR, ex);
            }
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR, ex);
        } catch (ResourceAccessException ex) {
            log.warn("Social Integration Service connection or timeout error accountId={} exceptionType={}",
                    accountId, ex.getClass().getSimpleName());
            throw new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, SAFE_UNAVAILABLE_ERROR, ex);
        } catch (RestClientException ex) {
            log.warn("Social Integration Service client failure accountId={} exceptionType={}",
                    accountId, ex.getClass().getSimpleName());
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR, ex);
        }
    }

    private static void requireAccountId(UUID accountId) {
        if (accountId == null) {
            throw new ResourceNotFoundException("Connected social account was not found");
        }
    }

    private static void requireBearerToken(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            throw new AiGenerationException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required or the token is invalid"
            );
        }
    }

    private static void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new InvalidAnalyticsRequestException("startDate and endDate must not be null");
        }
        if (startDate.isAfter(endDate)) {
            throw new InvalidAnalyticsRequestException("startDate must not be after endDate");
        }
        long inclusiveDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (inclusiveDays > MAX_INCLUSIVE_RANGE_DAYS) {
            throw new InvalidAnalyticsRequestException(
                    "Reporting date range must not exceed " + MAX_INCLUSIVE_RANGE_DAYS + " inclusive days"
            );
        }
    }

    private static int validatePageSize(Integer size) {
        int resolved = size != null ? size : DEFAULT_VIDEO_PAGE_SIZE;
        if (resolved < MIN_VIDEO_PAGE_SIZE || resolved > MAX_VIDEO_PAGE_SIZE) {
            throw new InvalidAnalyticsRequestException(
                    "Video sample size must be between " + MIN_VIDEO_PAGE_SIZE + " and " + MAX_VIDEO_PAGE_SIZE
            );
        }
        return resolved;
    }

    private static RestClient createConfiguredRestClient(SocialServiceProperties properties) {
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

    private static String resolveBaseUrl(SocialServiceProperties properties) {
        return (properties != null && properties.baseUrl() != null && !properties.baseUrl().isBlank())
                ? properties.baseUrl().trim()
                : DEFAULT_BASE_URL;
    }
}
