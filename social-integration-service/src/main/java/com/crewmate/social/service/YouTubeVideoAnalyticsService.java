package com.crewmate.social.service;

import com.crewmate.social.dto.DailyMetricPoint;
import com.crewmate.social.dto.VideoAnalyticsDetailResponse;
import com.crewmate.social.dto.VideoAnalyticsItem;
import com.crewmate.social.dto.VideoAnalyticsMetrics;
import com.crewmate.social.dto.VideoAnalyticsPageResponse;
import com.crewmate.social.dto.VideoMetadataResponse;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.exception.ResourceNotFoundException;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsReportTable;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsRow;
import com.crewmate.social.service.YouTubeVideoClient.PlaylistVideoPage;
import com.crewmate.social.service.YouTubeVideoClient.VideoMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Retrieves cursor-paginated uploaded YouTube videos paired with live reporting-window
 * analytics metrics for an authenticated creator's connected YouTube account.
 */
@Service
public class YouTubeVideoAnalyticsService {

    public static final String VIDEO_METRICS = YouTubeAnalyticsService.CHANNEL_METRICS;
    private static final List<String> REQUIRED_SCOPES = List.of(
            YouTubeAnalyticsValidationSupport.YOUTUBE_READONLY_SCOPE,
            YouTubeAnalyticsValidationSupport.YOUTUBE_ANALYTICS_SCOPE
    );
    private static final Logger log = LoggerFactory.getLogger(YouTubeVideoAnalyticsService.class);

    private final SocialAccountService socialAccountService;
    private final YouTubeAccessTokenResolver tokenResolver;
    private final YouTubeVideoClient videoClient;
    private final YouTubeAnalyticsClient analyticsClient;
    private final YouTubeAnalyticsCache analyticsCache;
    private final Clock clock;

    public YouTubeVideoAnalyticsService(
            SocialAccountService socialAccountService,
            YouTubeAccessTokenResolver tokenResolver,
            YouTubeVideoClient videoClient,
            YouTubeAnalyticsClient analyticsClient,
            YouTubeAnalyticsCache analyticsCache,
            Clock clock
    ) {
        this.socialAccountService = socialAccountService;
        this.tokenResolver = tokenResolver;
        this.videoClient = videoClient;
        this.analyticsClient = analyticsClient;
        this.analyticsCache = analyticsCache;
        this.clock = clock;
    }

    /**
     * Lists a page of uploaded videos for the owned YouTube account, preserving uploads-playlist
     * order and filling zero-valued metrics when YouTube Analytics omits rows for inactive videos.
     */
    public VideoAnalyticsPageResponse listVideoAnalytics(
            UUID userId,
            UUID accountId,
            LocalDate startDate,
            LocalDate endDate,
            String pageToken,
            Integer size
    ) {
        YouTubeAnalyticsValidationSupport.ResolvedDateRange dateRange =
                YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(clock, startDate, endDate);
        int pageSize = YouTubeAnalyticsValidationSupport.validateVideoPageSize(size);
        String normalizedPageToken = (pageToken != null && !pageToken.isBlank()) ? pageToken.trim() : null;

        SocialAccount account = socialAccountService.getOwnedAccount(userId, accountId);
        YouTubeAnalyticsValidationSupport.validateActiveYouTubeAccount(
                socialAccountService,
                account,
                REQUIRED_SCOPES
        );

        return analyticsCache.getOrLoad(
                account,
                "videos",
                Arrays.asList(dateRange.startDate(), dateRange.endDate(), pageSize, normalizedPageToken),
                VideoAnalyticsPageResponse.class,
                () -> fetchVideoAnalyticsPage(account, dateRange, normalizedPageToken, pageSize)
        );
    }

    private VideoAnalyticsPageResponse fetchVideoAnalyticsPage(
            SocialAccount account,
            YouTubeAnalyticsValidationSupport.ResolvedDateRange dateRange,
            String normalizedPageToken,
            int pageSize
    ) {
        String channelId = account.getExternalAccountId();
        VideoAnalyticsBundle bundle = tokenResolver.executeWithValidAccessToken(account, accessToken -> {
            String uploadsPlaylistId = videoClient.resolveUploadsPlaylistId(accessToken, channelId);
            PlaylistVideoPage playlistPage = videoClient.listUploadedVideos(
                    accessToken,
                    uploadsPlaylistId,
                    pageSize,
                    normalizedPageToken
            );

            if (playlistPage.videoIds().isEmpty()) {
                return new VideoAnalyticsBundle(
                        playlistPage,
                        List.of(),
                        new AnalyticsReportTable(List.of())
                );
            }

            List<String> distinctVideoIds = playlistPage.videoIds().stream()
                    .distinct()
                    .toList();
            List<VideoMetadata> metadataList = videoClient.fetchVideosMetadata(accessToken, distinctVideoIds);
            String videoFilter = "video==" + String.join(",", distinctVideoIds);

            AnalyticsReportTable analyticsTable = analyticsClient.queryReport(
                    accessToken,
                    channelId,
                    dateRange.startDate(),
                    dateRange.endDate(),
                    VIDEO_METRICS,
                    "video",
                    "-views",
                    videoFilter,
                    YouTubeVideoClient.MAX_PAGE_SIZE
            );

            return new VideoAnalyticsBundle(playlistPage, metadataList, analyticsTable);
        });

        List<VideoAnalyticsItem> items = assembleOrderedItems(bundle);
        log.info(
                "Retrieved YouTube video analytics list accountId={} userId={} itemCount={}",
                account.getId(),
                account.getUserId(),
                items.size()
        );

        return new VideoAnalyticsPageResponse(
                items,
                bundle.playlistPage().nextPageToken(),
                bundle.playlistPage().prevPageToken(),
                bundle.playlistPage().totalResults(),
                dateRange.startDate(),
                dateRange.endDate()
        );
    }

    /**
     * Retrieves detailed aggregate and daily analytics for a single video owned by the connected
     * YouTube channel over the resolved Pacific Time reporting window.
     */
    public VideoAnalyticsDetailResponse getVideoAnalyticsDetail(
            UUID userId,
            UUID accountId,
            String videoId,
            LocalDate startDate,
            LocalDate endDate
    ) {
        String validatedVideoId = YouTubeAnalyticsValidationSupport.validateVideoId(videoId);
        YouTubeAnalyticsValidationSupport.ResolvedDateRange dateRange =
                YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(clock, startDate, endDate);

        SocialAccount account = socialAccountService.getOwnedAccount(userId, accountId);
        YouTubeAnalyticsValidationSupport.validateActiveYouTubeAccount(
                socialAccountService,
                account,
                REQUIRED_SCOPES
        );

        return analyticsCache.getOrLoad(
                account,
                "video-detail",
                List.of(dateRange.startDate(), dateRange.endDate(), validatedVideoId),
                VideoAnalyticsDetailResponse.class,
                () -> fetchVideoAnalyticsDetail(account, dateRange, validatedVideoId)
        );
    }

    private VideoAnalyticsDetailResponse fetchVideoAnalyticsDetail(
            SocialAccount account,
            YouTubeAnalyticsValidationSupport.ResolvedDateRange dateRange,
            String validatedVideoId
    ) {
        String channelId = account.getExternalAccountId();
        VideoDetailBundle bundle = tokenResolver.executeWithValidAccessToken(account, accessToken -> {
            List<VideoMetadata> metadataList = videoClient.fetchVideosMetadata(
                    accessToken,
                    List.of(validatedVideoId)
            );
            VideoMetadata ownedVideo = metadataList.stream()
                    .filter(item -> item != null && validatedVideoId.equals(item.videoId()))
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("YouTube video not found"));

            if (ownedVideo.channelId() == null || !channelId.equals(ownedVideo.channelId())) {
                throw new ResourceNotFoundException("YouTube video not found");
            }

            String videoFilter = "video==" + validatedVideoId;
            AnalyticsReportTable aggregateReport = analyticsClient.queryReport(
                    accessToken,
                    channelId,
                    dateRange.startDate(),
                    dateRange.endDate(),
                    VIDEO_METRICS,
                    null,
                    null,
                    videoFilter,
                    null
            );
            AnalyticsReportTable dailyReport = analyticsClient.queryReport(
                    accessToken,
                    channelId,
                    dateRange.startDate(),
                    dateRange.endDate(),
                    VIDEO_METRICS,
                    "day",
                    "day",
                    videoFilter,
                    null
            );

            return new VideoDetailBundle(ownedVideo, aggregateReport, dailyReport);
        });

        VideoMetadataResponse videoMetadata = toVideoMetadataResponse(bundle.video());
        VideoAnalyticsMetrics summary = mapSummary(bundle.aggregate());
        List<DailyMetricPoint> dailyMetrics = YouTubeAnalyticsValidationSupport.mapDailyMetrics(bundle.daily());

        log.info(
                "Retrieved YouTube video analytics detail accountId={} userId={} daysCount={}",
                account.getId(),
                account.getUserId(),
                dailyMetrics.size()
        );

        return new VideoAnalyticsDetailResponse(
                account.getId(),
                channelId,
                account.getExternalAccountName(),
                dateRange.startDate(),
                dateRange.endDate(),
                videoMetadata,
                summary,
                dailyMetrics
        );
    }

    private VideoMetadataResponse toVideoMetadataResponse(VideoMetadata metadata) {
        return new VideoMetadataResponse(
                metadata.videoId(),
                metadata.title(),
                metadata.description(),
                metadata.thumbnailUrl(),
                metadata.publishedAt(),
                metadata.durationSeconds(),
                metadata.privacyStatus()
        );
    }

    private VideoAnalyticsMetrics mapSummary(AnalyticsReportTable aggregateReport) {
        if (aggregateReport == null || aggregateReport.isEmpty()) {
            return VideoAnalyticsMetrics.empty();
        }
        AnalyticsRow row = aggregateReport.rows().get(0);
        return mapVideoMetrics(row);
    }

    private List<VideoAnalyticsItem> assembleOrderedItems(VideoAnalyticsBundle bundle) {
        List<String> orderedVideoIds = bundle.playlistPage().videoIds();
        if (orderedVideoIds.isEmpty()) {
            return List.of();
        }

        Map<String, VideoMetadata> metadataByVideoId = new HashMap<>();
        if (bundle.metadataList() != null) {
            for (VideoMetadata metadata : bundle.metadataList()) {
                if (metadata != null && metadata.videoId() != null) {
                    metadataByVideoId.putIfAbsent(metadata.videoId(), metadata);
                }
            }
        }

        Map<String, AnalyticsRow> analyticsByVideoId = new HashMap<>();
        if (bundle.analyticsTable() != null && bundle.analyticsTable().rows() != null) {
            for (AnalyticsRow row : bundle.analyticsTable().rows()) {
                if (row != null) {
                    analyticsByVideoId.putIfAbsent(row.getString("video"), row);
                }
            }
        }

        List<VideoAnalyticsItem> items = new ArrayList<>(orderedVideoIds.size());
        for (String videoId : orderedVideoIds) {
            VideoMetadata metadata = metadataByVideoId.get(videoId);
            AnalyticsRow analyticsRow = analyticsByVideoId.get(videoId);
            VideoAnalyticsMetrics metrics = mapVideoMetrics(analyticsRow);

            if (metadata != null) {
                items.add(new VideoAnalyticsItem(
                        videoId,
                        metadata.title(),
                        metadata.description(),
                        metadata.thumbnailUrl(),
                        metadata.publishedAt(),
                        metadata.durationSeconds(),
                        metadata.privacyStatus(),
                        metrics
                ));
            } else {
                items.add(new VideoAnalyticsItem(
                        videoId,
                        "",
                        "",
                        null,
                        null,
                        null,
                        null,
                        metrics
                ));
            }
        }
        return List.copyOf(items);
    }

    private VideoAnalyticsMetrics mapVideoMetrics(AnalyticsRow row) {
        if (row == null) {
            return VideoAnalyticsMetrics.empty();
        }
        return new VideoAnalyticsMetrics(
                row.getLong("views"),
                row.getLong("estimatedMinutesWatched"),
                row.getRoundedSeconds("averageViewDuration"),
                row.getLong("likes"),
                row.getLong("comments"),
                row.getLong("shares"),
                row.getLong("subscribersGained"),
                row.getLong("subscribersLost")
        );
    }

    private record VideoAnalyticsBundle(
            PlaylistVideoPage playlistPage,
            List<VideoMetadata> metadataList,
            AnalyticsReportTable analyticsTable
    ) {
    }

    private record VideoDetailBundle(
            VideoMetadata video,
            AnalyticsReportTable aggregate,
            AnalyticsReportTable daily
    ) {
    }
}
