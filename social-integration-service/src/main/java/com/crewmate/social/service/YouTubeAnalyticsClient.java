package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HTTP client for querying live reports from Google's YouTube Analytics API v2 ({@code /v2/reports}).
 */
@Service
public class YouTubeAnalyticsClient {

    private static final Logger log = LoggerFactory.getLogger(YouTubeAnalyticsClient.class);
    private static final String SAFE_ANALYTICS_ERROR = "Failed to retrieve YouTube Analytics report";
    private static final String SAFE_QUOTA_ERROR =
            "YouTube Analytics quota or rate limit exceeded. Please try again later.";

    private final RestClient restClient;

    @Autowired
    public YouTubeAnalyticsClient(GoogleApiProperties apiProperties) {
        this(GoogleApiErrorClassifier.createRestClient(
                apiProperties,
                apiProperties.resolvedYoutubeAnalyticsBaseUrl()
        ));
    }

    /**
     * Test constructor allowing {@link RestClient.Builder} to bind to {@code MockRestServiceServer}.
     */
    public YouTubeAnalyticsClient(RestClient.Builder restClientBuilder, GoogleApiProperties apiProperties) {
        this(restClientBuilder.baseUrl(apiProperties.resolvedYoutubeAnalyticsBaseUrl()).build());
    }

    private YouTubeAnalyticsClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Queries YouTube Analytics API v2 {@code /v2/reports} for a specific channel and parses
     * rows dynamically using returned {@code columnHeaders}.
     */
    public AnalyticsReportTable queryChannelReport(
            String accessToken,
            String channelId,
            LocalDate startDate,
            LocalDate endDate,
            String metrics,
            String dimensions,
            String sort
    ) {
        return queryReport(accessToken, channelId, startDate, endDate, metrics, dimensions, sort, null, null);
    }

    /**
     * Queries YouTube Analytics API v2 {@code /v2/reports} with optional {@code dimensions}, {@code sort},
     * {@code filters}, and {@code maxResults} parameters for channel or video-level reports.
     */
    public AnalyticsReportTable queryReport(
            String accessToken,
            String channelId,
            LocalDate startDate,
            LocalDate endDate,
            String metrics,
            String dimensions,
            String sort,
            String filters,
            Integer maxResults
    ) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new GoogleAuthorizationRevokedException();
        }
        if (channelId == null || channelId.isBlank()) {
            throw new IllegalArgumentException("YouTube channel ID is required");
        }
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Start date and end date are required");
        }
        if (metrics == null || metrics.isBlank()) {
            throw new IllegalArgumentException("Analytics metrics are required");
        }
        if (maxResults != null && maxResults < 1) {
            throw new IllegalArgumentException("maxResults must be at least 1");
        }

        Map<String, Object> uriVars = new HashMap<>();
        uriVars.put("ids", "channel==" + channelId.trim());
        uriVars.put("startDate", startDate.toString());
        uriVars.put("endDate", endDate.toString());
        uriVars.put("metrics", metrics.trim());

        boolean hasDimensions = dimensions != null && !dimensions.isBlank();
        boolean hasSort = sort != null && !sort.isBlank();
        boolean hasFilters = filters != null && !filters.isBlank();
        boolean hasMaxResults = maxResults != null;
        if (hasDimensions) {
            uriVars.put("dimensions", dimensions.trim());
        }
        if (hasSort) {
            uriVars.put("sort", sort.trim());
        }
        if (hasFilters) {
            uriVars.put("filters", filters.trim());
        }
        if (hasMaxResults) {
            uriVars.put("maxResults", maxResults);
        }

        Set<String> expectedColumns = collectExpectedColumns(metrics, dimensions);

        try {
            RawAnalyticsResponse response = restClient.get()
                    .uri(uriBuilder -> {
                        uriBuilder.path("/v2/reports")
                                .queryParam("ids", "{ids}")
                                .queryParam("startDate", "{startDate}")
                                .queryParam("endDate", "{endDate}")
                                .queryParam("metrics", "{metrics}");
                        if (hasDimensions) {
                            uriBuilder.queryParam("dimensions", "{dimensions}");
                        }
                        if (hasSort) {
                            uriBuilder.queryParam("sort", "{sort}");
                        }
                        if (hasFilters) {
                            uriBuilder.queryParam("filters", "{filters}");
                        }
                        if (hasMaxResults) {
                            uriBuilder.queryParam("maxResults", "{maxResults}");
                        }
                        return uriBuilder.build(uriVars);
                    })
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(RawAnalyticsResponse.class);

            if (response == null) {
                log.warn("YouTube Analytics endpoint returned null response");
                throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR);
            }

            return parseReportTable(response, expectedColumns);
        } catch (GoogleAuthorizationRevokedException | SocialIntegrationException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("YouTube Analytics endpoint returned HTTP error status={}", statusCode);
            if (statusCode == 401) {
                throw new GoogleAuthorizationRevokedException(ex);
            }
            if (statusCode == 403) {
                if (GoogleApiErrorClassifier.isQuotaOrRateLimit403(ex)) {
                    throw new SocialIntegrationException(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            SAFE_QUOTA_ERROR,
                            ex
                    );
                }
                throw new SocialIntegrationException(
                        HttpStatus.FORBIDDEN,
                        "YouTube Analytics permission was denied or is insufficient for this account",
                        ex
                );
            }
            if (statusCode == 400) {
                throw new SocialIntegrationException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid YouTube Analytics request parameters",
                        ex
                );
            }
            if (statusCode == 429) {
                throw new SocialIntegrationException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        SAFE_QUOTA_ERROR,
                        ex
                );
            }
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR, ex);
        } catch (ResourceAccessException ex) {
            log.warn("YouTube Analytics endpoint connection or timeout error exceptionType={}",
                    ex.getClass().getSimpleName());
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR, ex);
        } catch (RestClientException ex) {
            log.warn("YouTube Analytics endpoint client failure exceptionType={}", ex.getClass().getSimpleName());
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR, ex);
        }
    }

    private Set<String> collectExpectedColumns(String metrics, String dimensions) {
        Set<String> expected = new HashSet<>();
        Arrays.stream(metrics.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .forEach(expected::add);
        if (dimensions != null && !dimensions.isBlank()) {
            Arrays.stream(dimensions.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .forEach(expected::add);
        }
        return expected;
    }

    private AnalyticsReportTable parseReportTable(
            RawAnalyticsResponse response,
            Set<String> expectedColumns
    ) {
        List<RawColumnHeader> headers = response.columnHeaders();
        List<List<Object>> rawRows = response.rows();

        if (rawRows == null || rawRows.isEmpty()) {
            return new AnalyticsReportTable(List.of());
        }

        if (headers == null || headers.isEmpty()) {
            log.warn("YouTube Analytics endpoint returned rows without columnHeaders");
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR);
        }

        Map<String, Integer> headerIndexes = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            RawColumnHeader header = headers.get(i);
            if (header != null && header.name() != null && !header.name().isBlank()) {
                headerIndexes.put(header.name(), i);
            }
        }

        for (String expectedColumn : expectedColumns) {
            if (!headerIndexes.containsKey(expectedColumn)) {
                log.warn("YouTube Analytics response missing expected column header={}", expectedColumn);
                throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR);
            }
        }

        List<AnalyticsRow> parsedRows = new ArrayList<>(rawRows.size());
        for (List<Object> rawRow : rawRows) {
            if (rawRow != null) {
                parsedRows.add(new AnalyticsRow(headerIndexes, rawRow));
            }
        }
        return new AnalyticsReportTable(List.copyOf(parsedRows));
    }

    public record AnalyticsReportTable(List<AnalyticsRow> rows) {
        public boolean isEmpty() {
            return rows == null || rows.isEmpty();
        }
    }

    public static final class AnalyticsRow {

        private final Map<String, Integer> headerIndexes;
        private final List<Object> values;

        private AnalyticsRow(Map<String, Integer> headerIndexes, List<Object> values) {
            this.headerIndexes = headerIndexes;
            this.values = values;
        }

        public static AnalyticsRow of(Map<String, Integer> headerIndexes, List<Object> values) {
            return new AnalyticsRow(headerIndexes, values);
        }

        public long getLong(String columnName) {
            Object raw = getRaw(columnName);
            if (raw == null) {
                return 0L;
            }
            if (raw instanceof Number number) {
                return number.longValue();
            }
            try {
                return new BigDecimal(raw.toString().trim()).longValue();
            } catch (NumberFormatException ex) {
                throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR, ex);
            }
        }

        public long getRoundedSeconds(String columnName) {
            Object raw = getRaw(columnName);
            if (raw == null) {
                return 0L;
            }
            if (raw instanceof Number number) {
                return Math.round(number.doubleValue());
            }
            try {
                return Math.round(Double.parseDouble(raw.toString().trim()));
            } catch (NumberFormatException ex) {
                throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR, ex);
            }
        }

        public LocalDate getLocalDate(String columnName) {
            Object raw = getRaw(columnName);
            if (raw == null || raw.toString().isBlank()) {
                throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR);
            }
            try {
                return LocalDate.parse(raw.toString().trim());
            } catch (DateTimeParseException ex) {
                throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR, ex);
            }
        }

        public String getString(String columnName) {
            Object raw = getRaw(columnName);
            if (raw == null || raw.toString().isBlank()) {
                throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_ANALYTICS_ERROR);
            }
            return raw.toString().trim();
        }

        private Object getRaw(String columnName) {
            Integer index = headerIndexes.get(columnName);
            if (index == null || index < 0 || index >= values.size()) {
                return null;
            }
            return values.get(index);
        }
    }

    private record RawAnalyticsResponse(
            List<RawColumnHeader> columnHeaders,
            List<List<Object>> rows
    ) {
    }

    private record RawColumnHeader(
            String name,
            String columnType,
            String dataType
    ) {
    }
}
