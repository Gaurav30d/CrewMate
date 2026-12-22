package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.config.UserBrandServiceProperties;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.CreatorProfileContextDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto;
import com.crewmate.aigen.dto.SaveBrandBrainSnapshotDto;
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
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Authenticated HTTP client for retrieving Brand Brain context (Bearer JWT forwarding)
 * and persisting analyzed Brand Brain snapshots (internal shared-secret + delegated user ID)
 * against User &amp; Brand Service.
 */
@Service
@EnableConfigurationProperties(UserBrandServiceProperties.class)
public class UserBrandClient {

    static final String INTERNAL_SECRET_HEADER = "X-Internal-Secret";
    static final String DELEGATED_USER_ID_HEADER = "X-Delegated-User-Id";

    private static final Logger log = LoggerFactory.getLogger(UserBrandClient.class);
    private static final String DEFAULT_BASE_URL = "http://localhost:8081";
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 2000;
    private static final int DEFAULT_READ_TIMEOUT_MS = 5000;

    private static final String SAFE_CONTEXT_ERROR =
            "Failed to retrieve creator Brand Brain context. Please try again later.";
    private static final String SAFE_BRAND_BRAIN_ERROR =
            "Failed to retrieve creator Brand Brain. Please try again later.";
    private static final String SAFE_SNAPSHOT_ERROR =
            "Failed to persist Brand Brain analysis snapshot. Please try again later.";
    private static final String SAFE_UNAVAILABLE_ERROR =
            "User & Brand service is temporarily unavailable. Please try again later.";
    private static final String SAFE_INTERNAL_CONFIG_ERROR =
            "Internal service authentication is not configured.";

    private final RestClient restClient;
    private final String internalSecret;

    @Autowired
    public UserBrandClient(UserBrandServiceProperties properties) {
        this(createConfiguredRestClient(properties), properties);
    }

    /**
     * Allows unit tests to bind a {@link RestClient.Builder} to {@code MockRestServiceServer}.
     */
    public UserBrandClient(RestClient.Builder restClientBuilder, UserBrandServiceProperties properties) {
        this(restClientBuilder.baseUrl(resolveBaseUrl(properties)).build(), properties);
    }

    private UserBrandClient(RestClient restClient, UserBrandServiceProperties properties) {
        this.restClient = restClient;
        this.internalSecret = properties != null ? properties.internalSecret() : null;
    }

    /**
     * Fetches the authenticated creator's effective Brand Brain context using their Bearer JWT.
     */
    public BrandBrainContextDto fetchBrandBrainContext(String bearerToken) {
        requireBearerToken(bearerToken);

        BrandBrainContextDto response = executeRequest(
                "fetch_context",
                null,
                SAFE_CONTEXT_ERROR,
                () -> restClient.get()
                        .uri("/api/brand-brain/context")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                        .accept(MediaType.APPLICATION_JSON)
                        .retrieve()
                        .body(BrandBrainContextDto.class)
        );

        if (response == null) {
            log.warn("User & Brand Service returned null Brand Brain context payload");
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_CONTEXT_ERROR);
        }

        return normalizeContext(response);
    }

    /**
     * Fetches the authenticated creator's full persisted Brand Brain (including pending,
     * active, and rejected attributes) using their Bearer JWT.
     */
    public PersistedBrandBrainDto fetchBrandBrain(String bearerToken) {
        requireBearerToken(bearerToken);

        PersistedBrandBrainDto response = executeRequest(
                "fetch_brand_brain",
                null,
                SAFE_BRAND_BRAIN_ERROR,
                () -> restClient.get()
                        .uri("/api/brand-brain")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                        .accept(MediaType.APPLICATION_JSON)
                        .retrieve()
                        .body(PersistedBrandBrainDto.class)
        );

        if (response == null) {
            log.warn("User & Brand Service returned null Brand Brain payload");
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_BRAND_BRAIN_ERROR);
        }

        return normalizePersistedBrandBrain(response);
    }

    /**
     * Persists an analyzed Brand Brain snapshot through User &amp; Brand Service's internal API.
     * Fails closed before issuing any HTTP request if the internal secret is missing or blank.
     */
    public PersistedBrandBrainDto saveAnalyzedSnapshot(UUID userId, SaveBrandBrainSnapshotDto request) {
        if (userId == null) {
            throw new AiGenerationException(HttpStatus.BAD_REQUEST, "User ID is required");
        }
        if (request == null) {
            throw new AiGenerationException(HttpStatus.BAD_REQUEST, "Brand Brain snapshot request is required");
        }
        if (!StringUtils.hasText(internalSecret)) {
            log.error("Cannot save Brand Brain snapshot for userId={}: internal service secret is missing", userId);
            throw new AiGenerationException(HttpStatus.INTERNAL_SERVER_ERROR, SAFE_INTERNAL_CONFIG_ERROR);
        }

        PersistedBrandBrainDto response = executeRequest(
                "save_snapshot",
                userId,
                SAFE_SNAPSHOT_ERROR,
                () -> restClient.put()
                        .uri("/api/internal/brand-brain/users/{userId}/snapshot", userId)
                        .header(INTERNAL_SECRET_HEADER, internalSecret)
                        .header(DELEGATED_USER_ID_HEADER, userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(request)
                        .retrieve()
                        .body(PersistedBrandBrainDto.class)
        );

        if (response == null) {
            log.warn("User & Brand Service returned null Brand Brain snapshot response for userId={}", userId);
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_SNAPSHOT_ERROR);
        }

        return normalizePersistedBrandBrain(response);
    }

    private <T> T executeRequest(
            String operation,
            UUID userId,
            String safeUpstreamError,
            Supplier<T> call
    ) {
        try {
            return call.get();
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("User & Brand Service request failed operation={} userId={} status={}",
                    operation, userId, statusCode);
            if (statusCode == 404) {
                throw new ResourceNotFoundException("Brand Brain resource was not found");
            }
            if (statusCode == 400) {
                throw new AiGenerationException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid Brand Brain request parameters",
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
                        "Not authorized to access the requested Brand Brain resource",
                        ex
                );
            }
            if (statusCode == 409) {
                throw new AiGenerationException(
                        HttpStatus.CONFLICT,
                        "Brand Brain update conflicted with existing data",
                        ex
                );
            }
            if (statusCode == 429 || statusCode == 503) {
                throw new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, SAFE_UNAVAILABLE_ERROR, ex);
            }
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, safeUpstreamError, ex);
        } catch (ResourceAccessException ex) {
            log.warn("User & Brand Service connection or timeout error operation={} userId={} exceptionType={}",
                    operation, userId, ex.getClass().getSimpleName());
            throw new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, SAFE_UNAVAILABLE_ERROR, ex);
        } catch (RestClientException ex) {
            log.warn("User & Brand Service client failure operation={} userId={} exceptionType={}",
                    operation, userId, ex.getClass().getSimpleName());
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, safeUpstreamError, ex);
        }
    }

    private BrandBrainContextDto normalizeContext(BrandBrainContextDto raw) {
        CreatorProfileContextDto profile = raw.creatorProfile() != null
                ? new CreatorProfileContextDto(
                        raw.creatorProfile().bio(),
                        raw.creatorProfile().niche(),
                        raw.creatorProfile().language(),
                        raw.creatorProfile().targetAudience(),
                        filterNonNull(raw.creatorProfile().contentPillars()),
                        raw.creatorProfile().brandVoice(),
                        raw.creatorProfile().brandPreferences(),
                        raw.creatorProfile().updatedAt()
                )
                : null;

        return new BrandBrainContextDto(
                raw.userId(),
                profile,
                raw.hasBrandBrain(),
                raw.brandBrainId(),
                raw.linkedSocialAccountId(),
                raw.channelName(),
                raw.sourceFingerprint(),
                raw.analysisSummary(),
                raw.lastAnalyzedAt(),
                filterNonNull(raw.activeAttributes()),
                filterNonNull(raw.excludedAttributes()),
                filterNonNull(raw.analyzedVideoIds())
        );
    }

    private PersistedBrandBrainDto normalizePersistedBrandBrain(PersistedBrandBrainDto raw) {
        return new PersistedBrandBrainDto(
                raw.exists(),
                raw.id(),
                raw.userId(),
                raw.linkedSocialAccountId(),
                raw.channelName(),
                raw.sourceFingerprint(),
                raw.analysisSummary(),
                raw.lastAnalyzedAt(),
                raw.createdAt(),
                raw.updatedAt(),
                filterNonNull(raw.pendingAttributes()),
                filterNonNull(raw.activeAttributes()),
                filterNonNull(raw.rejectedAttributes()),
                filterNonNull(raw.analyzedVideos())
        );
    }

    private static <T> List<T> filterNonNull(List<T> values) {
        return values != null ? values.stream().filter(Objects::nonNull).toList() : List.of();
    }

    private static void requireBearerToken(String bearerToken) {
        if (!StringUtils.hasText(bearerToken)) {
            throw new AiGenerationException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required or the token is invalid"
            );
        }
    }

    private static RestClient createConfiguredRestClient(UserBrandServiceProperties properties) {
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

    private static String resolveBaseUrl(UserBrandServiceProperties properties) {
        return (properties != null && StringUtils.hasText(properties.baseUrl()))
                ? properties.baseUrl().trim()
                : DEFAULT_BASE_URL;
    }
}
