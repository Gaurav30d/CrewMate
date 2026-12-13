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

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * HTTP client for YouTube Data API v3 video discovery, playlist pagination, and batched video metadata.
 */
@Service
public class YouTubeVideoClient {

    public static final int DEFAULT_PAGE_SIZE = YouTubeAnalyticsValidationSupport.DEFAULT_VIDEO_PAGE_SIZE;
    public static final int MIN_PAGE_SIZE = YouTubeAnalyticsValidationSupport.MIN_VIDEO_PAGE_SIZE;
    public static final int MAX_PAGE_SIZE = YouTubeAnalyticsValidationSupport.MAX_VIDEO_PAGE_SIZE;
    public static final int MAX_VIDEO_METADATA_BATCH_SIZE = 50;

    private static final Logger log = LoggerFactory.getLogger(YouTubeVideoClient.class);
    private static final String SAFE_VIDEO_ERROR = "Failed to retrieve YouTube video information";
    private static final String SAFE_QUOTA_ERROR =
            "YouTube Data API quota or rate limit exceeded. Please try again later.";

    private final RestClient restClient;

    @Autowired
    public YouTubeVideoClient(GoogleApiProperties apiProperties) {
        this(GoogleApiErrorClassifier.createRestClient(
                apiProperties,
                apiProperties.resolvedYoutubeApiBaseUrl()
        ));
    }

    /**
     * Test constructor allowing {@link RestClient.Builder} to bind to {@code MockRestServiceServer}.
     */
    public YouTubeVideoClient(RestClient.Builder restClientBuilder, GoogleApiProperties apiProperties) {
        this(restClientBuilder.baseUrl(apiProperties.resolvedYoutubeApiBaseUrl()).build());
    }

    private YouTubeVideoClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Resolves the authoritative uploads playlist ID from {@code contentDetails.relatedPlaylists.uploads}
     * via {@code GET /youtube/v3/channels}.
     */
    public String resolveUploadsPlaylistId(String accessToken, String channelId) {
        requireAccessToken(accessToken);
        if (channelId == null || channelId.isBlank()) {
            throw new IllegalArgumentException("YouTube channel ID is required");
        }

        Map<String, Object> uriVars = Map.of(
                "part", "contentDetails",
                "id", channelId.trim()
        );

        ChannelListResponse response = executeGet(
                accessToken,
                uriBuilder -> uriBuilder.path("/youtube/v3/channels")
                        .queryParam("part", "{part}")
                        .queryParam("id", "{id}")
                        .build(uriVars),
                ChannelListResponse.class
        );

        if (response == null || response.items() == null) {
            log.warn("YouTube channels contentDetails endpoint returned null payload");
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_VIDEO_ERROR);
        }
        if (response.items().isEmpty()) {
            throw new SocialIntegrationException(HttpStatus.NOT_FOUND, "Requested YouTube resource was not found");
        }

        ChannelContentItem item = response.items().get(0);
        String uploadsPlaylistId = item != null
                && item.contentDetails() != null
                && item.contentDetails().relatedPlaylists() != null
                ? trimToNull(item.contentDetails().relatedPlaylists().uploads())
                : null;

        if (uploadsPlaylistId == null) {
            log.warn("YouTube channels contentDetails endpoint omitted uploads playlist ID");
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_VIDEO_ERROR);
        }
        return uploadsPlaylistId;
    }

    /**
     * Lists uploaded video IDs from an uploads playlist via {@code GET /youtube/v3/playlistItems}
     * using opaque YouTube cursor tokens and bounded page sizes (default 10, max 10).
     */
    public PlaylistVideoPage listUploadedVideos(
            String accessToken,
            String uploadsPlaylistId,
            Integer size,
            String pageToken
    ) {
        requireAccessToken(accessToken);
        if (uploadsPlaylistId == null || uploadsPlaylistId.isBlank()) {
            throw new IllegalArgumentException("Uploads playlist ID is required");
        }
        int pageSize = YouTubeAnalyticsValidationSupport.validateVideoPageSize(size);
        String normalizedPageToken = trimToNull(pageToken);

        Map<String, Object> uriVars = new HashMap<>();
        uriVars.put("part", "contentDetails");
        uriVars.put("playlistId", uploadsPlaylistId.trim());
        uriVars.put("maxResults", pageSize);
        if (normalizedPageToken != null) {
            uriVars.put("pageToken", normalizedPageToken);
        }

        PlaylistItemListResponse response = executeGet(
                accessToken,
                uriBuilder -> {
                    uriBuilder.path("/youtube/v3/playlistItems")
                            .queryParam("part", "{part}")
                            .queryParam("playlistId", "{playlistId}")
                            .queryParam("maxResults", "{maxResults}");
                    if (normalizedPageToken != null) {
                        uriBuilder.queryParam("pageToken", "{pageToken}");
                    }
                    return uriBuilder.build(uriVars);
                },
                PlaylistItemListResponse.class
        );

        if (response == null) {
            log.warn("YouTube playlistItems endpoint returned null payload");
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_VIDEO_ERROR);
        }

        List<String> videoIds = new ArrayList<>();
        if (response.items() != null) {
            for (PlaylistItem item : response.items()) {
                if (item != null && item.contentDetails() != null) {
                    String videoId = trimToNull(item.contentDetails().videoId());
                    if (videoId != null) {
                        videoIds.add(videoId);
                    }
                }
            }
        }

        int totalResults = response.pageInfo() != null && response.pageInfo().totalResults() != null
                ? response.pageInfo().totalResults()
                : videoIds.size();

        return new PlaylistVideoPage(
                List.copyOf(videoIds),
                trimToNull(response.nextPageToken()),
                trimToNull(response.prevPageToken()),
                totalResults
        );
    }

    /**
     * Fetches batched video metadata via {@code GET /youtube/v3/videos} for up to 50 video IDs.
     */
    public List<VideoMetadata> fetchVideosMetadata(String accessToken, List<String> videoIds) {
        requireAccessToken(accessToken);
        if (videoIds == null || videoIds.isEmpty()) {
            return List.of();
        }
        if (videoIds.size() > MAX_VIDEO_METADATA_BATCH_SIZE) {
            throw new IllegalArgumentException(
                    "Video metadata batch size must not exceed " + MAX_VIDEO_METADATA_BATCH_SIZE
            );
        }

        List<String> normalizedIds = new ArrayList<>(videoIds.size());
        for (String id : videoIds) {
            String trimmed = trimToNull(id);
            if (trimmed == null) {
                throw new IllegalArgumentException("Video IDs must not contain blank values");
            }
            normalizedIds.add(trimmed);
        }

        Map<String, Object> uriVars = Map.of(
                "part", "snippet,contentDetails,status",
                "id", String.join(",", normalizedIds)
        );

        VideoListResponse response = executeGet(
                accessToken,
                uriBuilder -> uriBuilder.path("/youtube/v3/videos")
                        .queryParam("part", "{part}")
                        .queryParam("id", "{id}")
                        .build(uriVars),
                VideoListResponse.class
        );

        if (response == null) {
            log.warn("YouTube videos endpoint returned null payload");
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_VIDEO_ERROR);
        }
        if (response.items() == null || response.items().isEmpty()) {
            return List.of();
        }

        List<VideoMetadata> metadataList = new ArrayList<>(response.items().size());
        for (VideoItem item : response.items()) {
            if (item == null) {
                continue;
            }
            String videoId = trimToNull(item.id());
            if (videoId == null) {
                continue;
            }
            VideoSnippet snippet = item.snippet();
            VideoContentDetails contentDetails = item.contentDetails();
            VideoStatus status = item.status();

            String channelId = snippet != null ? trimToNull(snippet.channelId()) : null;
            String title = snippet != null && snippet.title() != null ? snippet.title().trim() : "";
            String description = snippet != null && snippet.description() != null ? snippet.description().trim() : "";
            Instant publishedAt = snippet != null ? parseInstantSafely(snippet.publishedAt()) : null;
            String thumbnailUrl = snippet != null ? selectThumbnailUrl(snippet.thumbnails()) : null;
            Long durationSeconds = contentDetails != null ? parseDurationSafely(contentDetails.duration()) : null;
            String privacyStatus = status != null ? trimToNull(status.privacyStatus()) : null;

            metadataList.add(new VideoMetadata(
                    videoId,
                    channelId,
                    title,
                    description,
                    publishedAt,
                    thumbnailUrl,
                    durationSeconds,
                    privacyStatus
            ));
        }
        return List.copyOf(metadataList);
    }

    private <T> T executeGet(
            String accessToken,
            Function<org.springframework.web.util.UriBuilder, URI> uriFunction,
            Class<T> responseType
    ) {
        try {
            return restClient.get()
                    .uri(uriFunction)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(responseType);
        } catch (GoogleAuthorizationRevokedException | SocialIntegrationException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("YouTube Data API endpoint returned HTTP error status={}", statusCode);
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
                        "YouTube Data API permission was denied or is insufficient for this account",
                        ex
                );
            }
            if (statusCode == 400) {
                throw new SocialIntegrationException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid YouTube Data API request parameters",
                        ex
                );
            }
            if (statusCode == 404) {
                throw new SocialIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "Requested YouTube resource was not found",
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
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_VIDEO_ERROR, ex);
        } catch (ResourceAccessException ex) {
            log.warn("YouTube Data API connection or timeout error exceptionType={}",
                    ex.getClass().getSimpleName());
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_VIDEO_ERROR, ex);
        } catch (RestClientException ex) {
            log.warn("YouTube Data API client failure exceptionType={}", ex.getClass().getSimpleName());
            throw new SocialIntegrationException(HttpStatus.BAD_GATEWAY, SAFE_VIDEO_ERROR, ex);
        }
    }

    private static void requireAccessToken(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new GoogleAuthorizationRevokedException();
        }
    }

    private static String selectThumbnailUrl(ThumbnailSet thumbnails) {
        if (thumbnails == null) {
            return null;
        }
        String high = thumbnails.high() != null ? trimToNull(thumbnails.high().url()) : null;
        if (high != null) {
            return high;
        }
        String medium = thumbnails.medium() != null ? trimToNull(thumbnails.medium().url()) : null;
        if (medium != null) {
            return medium;
        }
        return thumbnails.defaultThumbnail() != null ? trimToNull(thumbnails.defaultThumbnail().url()) : null;
    }

    private static Long parseDurationSafely(String isoDuration) {
        String trimmed = trimToNull(isoDuration);
        if (trimmed == null) {
            return null;
        }
        try {
            long seconds = Duration.parse(trimmed).getSeconds();
            return seconds >= 0 ? seconds : null;
        } catch (DateTimeParseException ex) {
            log.debug("Ignoring malformed YouTube ISO-8601 video duration");
            return null;
        }
    }

    private static Instant parseInstantSafely(String timestamp) {
        String trimmed = trimToNull(timestamp);
        if (trimmed == null) {
            return null;
        }
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ex) {
            log.debug("Ignoring malformed YouTube video publishedAt timestamp");
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record PlaylistVideoPage(
            List<String> videoIds,
            String nextPageToken,
            String prevPageToken,
            int totalResults
    ) {
    }

    public record VideoMetadata(
            String videoId,
            String channelId,
            String title,
            String description,
            Instant publishedAt,
            String thumbnailUrl,
            Long durationSeconds,
            String privacyStatus
    ) {
    }

    private record ChannelListResponse(List<ChannelContentItem> items) {
    }

    private record ChannelContentItem(ChannelContentDetails contentDetails) {
    }

    private record ChannelContentDetails(RelatedPlaylists relatedPlaylists) {
    }

    private record RelatedPlaylists(String uploads) {
    }

    private record PlaylistItemListResponse(
            String nextPageToken,
            String prevPageToken,
            PageInfo pageInfo,
            List<PlaylistItem> items
    ) {
    }

    private record PageInfo(Integer totalResults) {
    }

    private record PlaylistItem(PlaylistItemContentDetails contentDetails) {
    }

    private record PlaylistItemContentDetails(String videoId) {
    }

    private record VideoListResponse(List<VideoItem> items) {
    }

    private record VideoItem(
            String id,
            VideoSnippet snippet,
            VideoContentDetails contentDetails,
            VideoStatus status
    ) {
    }

    private record VideoSnippet(
            String channelId,
            String title,
            String description,
            String publishedAt,
            ThumbnailSet thumbnails
    ) {
    }

    private record ThumbnailSet(
            @com.fasterxml.jackson.annotation.JsonProperty("default") ThumbnailInfo defaultThumbnail,
            ThumbnailInfo medium,
            ThumbnailInfo high
    ) {
    }

    private record ThumbnailInfo(String url) {
    }

    private record VideoContentDetails(String duration) {
    }

    private record VideoStatus(String privacyStatus) {
    }
}
