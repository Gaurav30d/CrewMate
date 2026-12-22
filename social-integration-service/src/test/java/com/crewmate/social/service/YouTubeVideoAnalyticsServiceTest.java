package com.crewmate.social.service;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.dto.VideoAnalyticsDetailResponse;
import com.crewmate.social.dto.VideoAnalyticsMetrics;
import com.crewmate.social.dto.VideoAnalyticsPageResponse;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.ResourceNotFoundException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.repository.SocialAccountRepository;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsReportTable;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsRow;
import com.crewmate.social.service.YouTubeVideoClient.PlaylistVideoPage;
import com.crewmate.social.service.YouTubeVideoClient.VideoMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class YouTubeVideoAnalyticsServiceTest {

    private static final String TEST_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    // 2026-12-14T06:00:00Z is 2026-12-13 22:00 PST (America/Los_Angeles) -> default end=2026-12-11, start=2026-11-14
    private static final Instant FIXED_UTC_BOUNDARY = Instant.parse("2026-12-14T06:00:00Z");
    private static final LocalDate DEFAULT_START = LocalDate.of(2026, 11, 14);
    private static final LocalDate DEFAULT_END = LocalDate.of(2026, 12, 11);

    @Mock
    private SocialAccountRepository socialAccountRepository;

    @Mock
    private GoogleTokenClient googleTokenClient;

    @Mock
    private YouTubeVideoClient videoClient;

    @Mock
    private YouTubeAnalyticsClient analyticsClient;

    private TokenEncryptionService tokenEncryptionService;
    private SocialAccountService socialAccountService;
    private YouTubeVideoAnalyticsService videoAnalyticsService;

    @BeforeEach
    void setUp() {
        tokenEncryptionService = new TokenEncryptionService(TEST_AES_KEY);
        socialAccountService = new SocialAccountService(socialAccountRepository, tokenEncryptionService);
        Clock fixedClock = Clock.fixed(FIXED_UTC_BOUNDARY, ZoneOffset.UTC);
        YouTubeAccessTokenResolver tokenResolver = new YouTubeAccessTokenResolver(
                socialAccountService, tokenEncryptionService, googleTokenClient, fixedClock
        );
        videoAnalyticsService = new YouTubeVideoAnalyticsService(
                socialAccountService, tokenResolver, videoClient, analyticsClient, YouTubeAnalyticsCacheTest.disabledCache(), fixedClock
        );
    }

    @Test
    void preservesPlaylistOrderOverMetadataAndAnalyticsSortingFillsZeroActivityAndHandlesMissingMetadata() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(
                userId, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );

        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(account));
        when(videoClient.resolveUploadsPlaylistId("ya29.valid", "UC_OWNER")).thenReturn("UU_UPLOADS");
        // Playlist order: v1 (newest), v2 (inactive/missing analytics), v3 (unavailable metadata), v4 (top views)
        when(videoClient.listUploadedVideos("ya29.valid", "UU_UPLOADS", 10, null))
                .thenReturn(new PlaylistVideoPage(
                        List.of("v1", "v2", "v3", "v4"),
                        "NEXT_PAGE_1",
                        null,
                        25
                ));

        // Metadata returned in scrambled order and omits v3
        when(videoClient.fetchVideosMetadata("ya29.valid", List.of("v1", "v2", "v3", "v4")))
                .thenReturn(List.of(
                        new VideoMetadata("v4", "UC_OWNER", "Top Viewed Video", "Desc 4",
                                Instant.parse("2026-11-20T10:00:00Z"), "https://img/v4.jpg", 310L, "public"),
                        new VideoMetadata("v2", "UC_OWNER", "Quiet Video", "Desc 2",
                                Instant.parse("2026-11-25T10:00:00Z"), "https://img/v2.jpg", 65L, "unlisted"),
                        new VideoMetadata("v1", "UC_OWNER", "Newest Upload", "Desc 1",
                                Instant.parse("2026-12-01T10:00:00Z"), "https://img/v1.jpg", 42L, "public")
                ));

        // Analytics returned sorted by -views (v4 first, v3 next, v1 third; v2 omitted completely)
        Map<String, Integer> cols = Map.of(
                "video", 0,
                "views", 1,
                "estimatedMinutesWatched", 2,
                "averageViewDuration", 3,
                "likes", 4,
                "comments", 5,
                "shares", 6,
                "subscribersGained", 7,
                "subscribersLost", 8
        );
        AnalyticsRow v4Row = AnalyticsRow.of(cols, List.of("v4", 9000, 12000, 184.6, 500, 40, 22, 85, 3));
        AnalyticsRow v3Row = AnalyticsRow.of(cols, List.of("v3", 300, 210, 42.1, 15, 2, 1, 0, -1));
        AnalyticsRow v1Row = AnalyticsRow.of(cols, List.of("v1", 120, 80, 39.4, 9, 1, 0, 2, 0));

        when(analyticsClient.queryReport(
                "ya29.valid",
                "UC_OWNER",
                DEFAULT_START,
                DEFAULT_END,
                YouTubeVideoAnalyticsService.VIDEO_METRICS,
                "video",
                "-views",
                "video==v1,v2,v3,v4",
                10
        )).thenReturn(new AnalyticsReportTable(List.of(v4Row, v3Row, v1Row)));

        VideoAnalyticsPageResponse response = videoAnalyticsService.listVideoAnalytics(
                userId, accountId, null, null, null, null
        );

        assertThat(response.startDate()).isEqualTo(DEFAULT_START);
        assertThat(response.endDate()).isEqualTo(DEFAULT_END);
        assertThat(response.nextPageToken()).isEqualTo("NEXT_PAGE_1");
        assertThat(response.prevPageToken()).isNull();
        assertThat(response.totalResults()).isEqualTo(25);
        assertThat(response.items()).extracting(item -> item.videoId())
                .containsExactly("v1", "v2", "v3", "v4");

        // v1: metadata + metrics matched accurately
        assertThat(response.items().get(0).title()).isEqualTo("Newest Upload");
        assertThat(response.items().get(0).analytics().views()).isEqualTo(120L);
        assertThat(response.items().get(0).analytics().averageViewDurationSeconds()).isEqualTo(39L);

        // v2: missing analytics row -> preserved with zeroed metrics
        assertThat(response.items().get(1).title()).isEqualTo("Quiet Video");
        assertThat(response.items().get(1).analytics()).isEqualTo(VideoAnalyticsMetrics.empty());

        // v3: missing metadata -> blank safe placeholders (never borrows another video's metadata) + analytics kept
        assertThat(response.items().get(2).title()).isEmpty();
        assertThat(response.items().get(2).thumbnailUrl()).isNull();
        assertThat(response.items().get(2).durationSeconds()).isNull();
        assertThat(response.items().get(2).analytics().views()).isEqualTo(300L);
        assertThat(response.items().get(2).analytics().subscribersLost()).isEqualTo(-1L);

        // v4: top viewed last in playlist order
        assertThat(response.items().get(3).title()).isEqualTo("Top Viewed Video");
        assertThat(response.items().get(3).analytics().views()).isEqualTo(9000L);
        assertThat(response.items().get(3).analytics().averageViewDurationSeconds()).isEqualTo(185L);
    }

    @Test
    void supportsSubsequentPagesWithTokenExplicitDatesAndShortCircuitsEmptyPlaylists() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(
                userId, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );
        LocalDate explicitStart = LocalDate.of(2026, 12, 1);
        LocalDate explicitEnd = LocalDate.of(2026, 12, 10);

        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(account));
        when(videoClient.resolveUploadsPlaylistId("ya29.valid", "UC_OWNER")).thenReturn("UU_UPLOADS");
        when(videoClient.listUploadedVideos("ya29.valid", "UU_UPLOADS", 5, "CAUQAA"))
                .thenReturn(new PlaylistVideoPage(List.of("v10"), "NEXT_2", "PREV_0", 12));
        when(videoClient.fetchVideosMetadata("ya29.valid", List.of("v10")))
                .thenReturn(List.of(new VideoMetadata(
                        "v10", "UC_OWNER", "Page 2 Video", "Desc",
                        Instant.parse("2026-12-02T00:00:00Z"), "https://img/v10.jpg", 90L, "public"
                )));
        when(analyticsClient.queryReport(
                "ya29.valid", "UC_OWNER", explicitStart, explicitEnd,
                YouTubeVideoAnalyticsService.VIDEO_METRICS, "video", "-views", "video==v10", 10
        )).thenReturn(new AnalyticsReportTable(List.of()));

        VideoAnalyticsPageResponse page2 = videoAnalyticsService.listVideoAnalytics(
                userId, accountId, explicitStart, explicitEnd, " CAUQAA ", 5
        );
        assertThat(page2.startDate()).isEqualTo(explicitStart);
        assertThat(page2.endDate()).isEqualTo(explicitEnd);
        assertThat(page2.nextPageToken()).isEqualTo("NEXT_2");
        assertThat(page2.prevPageToken()).isEqualTo("PREV_0");
        assertThat(page2.totalResults()).isEqualTo(12);
        assertThat(page2.items()).hasSize(1);
        assertThat(page2.items().get(0).analytics()).isEqualTo(VideoAnalyticsMetrics.empty());

        // Empty playlist short-circuits metadata and Analytics API calls
        when(videoClient.listUploadedVideos("ya29.valid", "UU_UPLOADS", 10, null))
                .thenReturn(new PlaylistVideoPage(List.of(), null, null, 0));

        VideoAnalyticsPageResponse emptyPage = videoAnalyticsService.listVideoAnalytics(
                userId, accountId, null, null, null, null
        );
        assertThat(emptyPage.items()).isEmpty();
        assertThat(emptyPage.totalResults()).isZero();
        verify(videoClient).fetchVideosMetadata("ya29.valid", List.of("v10"));
        verify(analyticsClient).queryReport(
                "ya29.valid", "UC_OWNER", explicitStart, explicitEnd,
                YouTubeVideoAnalyticsService.VIDEO_METRICS, "video", "-views", "video==v10", 10
        );
    }

    @Test
    void validatesDatesAndPageSizeBeforeTouchingDbOrGoogleAndEnforcesOwnershipStatusAndDualScopes() {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        // Invalid date range & page size validated pre-DB
        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(
                owner, accountId, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 5), null, 10
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(
                owner, accountId, null, null, null, 11
        )).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(socialAccountRepository, videoClient, analyticsClient, googleTokenClient);

        // Foreign account -> 404
        when(socialAccountRepository.findByIdAndUserId(accountId, stranger)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(
                stranger, accountId, null, null, null, null
        )).isInstanceOf(ResourceNotFoundException.class);

        // Disconnected -> 409
        SocialAccount disconnected = buildAccount(
                owner, accountId, "UC_1", SocialConnectionStatus.DISCONNECTED,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(disconnected));
        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(owner, accountId, null, null, null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        // Missing youtube.readonly or yt-analytics.readonly -> 403
        SocialAccount analyticsOnlyScope = buildAccount(
                owner, accountId, "UC_1", SocialConnectionStatus.ACTIVE,
                "https://www.googleapis.com/auth/yt-analytics.readonly", FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(analyticsOnlyScope));
        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(owner, accountId, null, null, null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        SocialAccount dataOnlyScope = buildAccount(
                owner, accountId, "UC_1", SocialConnectionStatus.ACTIVE,
                "https://www.googleapis.com/auth/youtube.readonly", FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(dataOnlyScope));
        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(owner, accountId, null, null, null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(videoClient, analyticsClient);
    }

    @Test
    void refreshesExpiredTokenUnderLeaseAndPropagatesUpstreamErrorsSafely() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount expired = buildAccount(
                userId, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.minusSeconds(60)
        );
        SocialAccount renewed = buildAccount(
                userId, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(3600),
                "ya29.renewed"
        );

        when(socialAccountRepository.findByIdAndUserId(accountId, userId))
                .thenReturn(Optional.of(expired))
                .thenReturn(Optional.of(expired))
                .thenReturn(Optional.of(expired))
                .thenReturn(Optional.of(renewed));
        when(socialAccountRepository.acquireRefreshLease(eq(accountId), eq(userId), eq(SocialConnectionStatus.ACTIVE), anyString(), any(), any()))
                .thenReturn(1);
        GoogleTokenResult refreshedToken = new GoogleTokenResult(
                "ya29.renewed", null, FIXED_UTC_BOUNDARY.plusSeconds(3600),
                YouTubeOAuthService.YOUTUBE_SCOPES, "Bearer"
        );
        when(googleTokenClient.refreshAccessToken("1//refresh")).thenReturn(refreshedToken);
        when(socialAccountRepository.completeRefreshWithLease(
                eq(accountId), eq(userId), anyString(), anyString(), any(), any(), any(), eq(SocialConnectionStatus.ACTIVE), any()
        )).thenReturn(1);
        when(videoClient.resolveUploadsPlaylistId("ya29.renewed", "UC_OWNER")).thenReturn("UU_1");
        when(videoClient.listUploadedVideos("ya29.renewed", "UU_1", 10, null))
                .thenReturn(new PlaylistVideoPage(List.of(), null, null, 0));

        VideoAnalyticsPageResponse refreshedResult = videoAnalyticsService.listVideoAnalytics(
                userId, accountId, null, null, null, null
        );
        assertThat(refreshedResult.items()).isEmpty();

        // Quota 503 and timeout 502 from Analytics propagate rather than turning into empty rows
        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(renewed));
        when(videoClient.listUploadedVideos("ya29.renewed", "UU_1", 10, null))
                .thenReturn(new PlaylistVideoPage(List.of("v1"), null, null, 1));
        when(videoClient.fetchVideosMetadata("ya29.renewed", List.of("v1")))
                .thenReturn(List.of(new VideoMetadata("v1", "UC_OWNER", "Title", "", null, null, 10L, "public")));
        when(analyticsClient.queryReport(
                eq("ya29.renewed"), eq("UC_OWNER"), any(), any(), anyString(), anyString(), anyString(), anyString(), eq(10)
        )).thenThrow(new SocialIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, "Quota exceeded"));

        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(userId, accountId, null, null, null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        when(videoClient.resolveUploadsPlaylistId("ya29.renewed", "UC_OWNER"))
                .thenThrow(new GoogleAuthorizationRevokedException());
        assertThatThrownBy(() -> videoAnalyticsService.listVideoAnalytics(userId, accountId, null, null, null, null))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
    }

    @Test
    void retrievesVideoDetailWithDirectAggregateSummaryChronologicalDailyAndNegativeMetrics() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = buildAccount(
                userId, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );

        when(socialAccountRepository.findByIdAndUserId(accountId, userId)).thenReturn(Optional.of(account));
        Instant publishedAt = Instant.parse("2026-11-20T14:30:00Z");
        when(videoClient.fetchVideosMetadata("ya29.valid", List.of("vid_abc123")))
                .thenReturn(List.of(new VideoMetadata(
                        "vid_abc123",
                        "UC_OWNER",
                        "Detailed Video Title",
                        "Video summary description",
                        publishedAt,
                        "https://img/vid_abc123.jpg",
                        253L,
                        "public"
                )));

        Map<String, Integer> aggregateCols = Map.of(
                "views", 0, "estimatedMinutesWatched", 1, "averageViewDuration", 2,
                "likes", 3, "comments", 4, "shares", 5, "subscribersGained", 6, "subscribersLost", 7
        );
        // Aggregate averageViewDuration=112.6 -> rounded 113s directly from aggregate query (distinct from daily average)
        AnalyticsRow aggregateRow = AnalyticsRow.of(
                aggregateCols,
                List.of(5400, 9200, 112.6, 320, 28, 19, 45, -2)
        );

        Map<String, Integer> dailyCols = Map.of(
                "day", 0, "views", 1, "estimatedMinutesWatched", 2, "averageViewDuration", 3,
                "likes", 4, "comments", 5, "shares", 6, "subscribersGained", 7, "subscribersLost", 8
        );
        // Unsorted rows + nullable optional cell + negative value
        List<Object> day2Values = java.util.Arrays.asList("2026-12-02", 800, 1200, 60.0, null, 4, 2, 10, -1);
        AnalyticsRow day2 = AnalyticsRow.of(dailyCols, day2Values);
        AnalyticsRow day1 = AnalyticsRow.of(dailyCols, List.of("2026-12-01", 400, 700, 140.4, 25, 2, 1, 5, 0));

        when(analyticsClient.queryReport(
                "ya29.valid", "UC_OWNER", DEFAULT_START, DEFAULT_END,
                YouTubeVideoAnalyticsService.VIDEO_METRICS, null, null, "video==vid_abc123", null
        )).thenReturn(new AnalyticsReportTable(List.of(aggregateRow)));
        when(analyticsClient.queryReport(
                "ya29.valid", "UC_OWNER", DEFAULT_START, DEFAULT_END,
                YouTubeVideoAnalyticsService.VIDEO_METRICS, "day", "day", "video==vid_abc123", null
        )).thenReturn(new AnalyticsReportTable(List.of(day2, day1)));

        VideoAnalyticsDetailResponse detail = videoAnalyticsService.getVideoAnalyticsDetail(
                userId, accountId, " vid_abc123 ", null, null
        );

        assertThat(detail.accountId()).isEqualTo(accountId);
        assertThat(detail.channelId()).isEqualTo("UC_OWNER");
        assertThat(detail.channelName()).isEqualTo("Just Being Gaurav");
        assertThat(detail.startDate()).isEqualTo(DEFAULT_START);
        assertThat(detail.endDate()).isEqualTo(DEFAULT_END);

        assertThat(detail.video().videoId()).isEqualTo("vid_abc123");
        assertThat(detail.video().title()).isEqualTo("Detailed Video Title");
        assertThat(detail.video().description()).isEqualTo("Video summary description");
        assertThat(detail.video().thumbnailUrl()).isEqualTo("https://img/vid_abc123.jpg");
        assertThat(detail.video().publishedAt()).isEqualTo(publishedAt);
        assertThat(detail.video().durationSeconds()).isEqualTo(253L);
        assertThat(detail.video().privacyStatus()).isEqualTo("public");

        assertThat(detail.summary().views()).isEqualTo(5400L);
        assertThat(detail.summary().estimatedMinutesWatched()).isEqualTo(9200L);
        assertThat(detail.summary().averageViewDurationSeconds()).isEqualTo(113L);
        assertThat(detail.summary().likes()).isEqualTo(320L);
        assertThat(detail.summary().subscribersLost()).isEqualTo(-2L);

        assertThat(detail.dailyMetrics()).hasSize(2);
        assertThat(detail.dailyMetrics().get(0).date()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(detail.dailyMetrics().get(0).averageViewDurationSeconds()).isEqualTo(140L);
        assertThat(detail.dailyMetrics().get(1).date()).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(detail.dailyMetrics().get(1).likes()).isZero();
        assertThat(detail.dailyMetrics().get(1).subscribersLost()).isEqualTo(-1L);
    }

    @Test
    void enforcesDetailSecurityVideoOwnershipPreDbDateValidationAndEmptyOrUpstreamFailures() {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        // Date and videoId validation before DB/Google calls
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(
                owner, accountId, "vid1,vid2", null, null
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(
                owner, accountId, " ", null, null
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(
                owner, accountId, "vid_1", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1)
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(
                owner, accountId, "vid_1", LocalDate.of(2025, 12, 11), LocalDate.of(2026, 12, 11)
        )).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(socialAccountRepository, videoClient, analyticsClient, googleTokenClient);

        // Foreign account -> 404
        when(socialAccountRepository.findByIdAndUserId(accountId, stranger)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(
                stranger, accountId, "vid_1", null, null
        )).isInstanceOf(ResourceNotFoundException.class);

        // Inactive account -> 409, missing scope -> 403
        SocialAccount inactive = buildAccount(
                owner, accountId, "UC_OWNER", SocialConnectionStatus.DISCONNECTED,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(inactive));
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(owner, accountId, "vid_1", null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        SocialAccount missingDataScope = buildAccount(
                owner, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                "https://www.googleapis.com/auth/yt-analytics.readonly", FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(missingDataScope));
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(owner, accountId, "vid_1", null, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        // Video missing on videos.list -> 404 without calling analyticsClient
        SocialAccount active = buildAccount(
                owner, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(1800)
        );
        when(socialAccountRepository.findByIdAndUserId(accountId, owner)).thenReturn(Optional.of(active));
        when(videoClient.fetchVideosMetadata("ya29.valid", List.of("vid_missing"))).thenReturn(List.of());
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(
                owner, accountId, "vid_missing", null, null
        )).isInstanceOf(ResourceNotFoundException.class);

        // Video owned by another channel -> 404 without calling analyticsClient
        when(videoClient.fetchVideosMetadata("ya29.valid", List.of("vid_foreign")))
                .thenReturn(List.of(new VideoMetadata(
                        "vid_foreign", "UC_OTHER_CREATOR", "Foreign Video", "", null, null, 60L, "public"
                )));
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(
                owner, accountId, "vid_foreign", null, null
        )).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(analyticsClient);

        // Empty aggregate & empty daily analytics return zeroed summary and empty list
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 10);
        when(videoClient.fetchVideosMetadata("ya29.valid", List.of("vid_quiet")))
                .thenReturn(List.of(new VideoMetadata(
                        "vid_quiet", "UC_OWNER", "Quiet Video", "", null, null, 30L, "unlisted"
                )));
        when(analyticsClient.queryReport(
                "ya29.valid", "UC_OWNER", start, end,
                YouTubeVideoAnalyticsService.VIDEO_METRICS, null, null, "video==vid_quiet", null
        )).thenReturn(new AnalyticsReportTable(List.of()));
        when(analyticsClient.queryReport(
                "ya29.valid", "UC_OWNER", start, end,
                YouTubeVideoAnalyticsService.VIDEO_METRICS, "day", "day", "video==vid_quiet", null
        )).thenReturn(new AnalyticsReportTable(List.of()));

        VideoAnalyticsDetailResponse quiet = videoAnalyticsService.getVideoAnalyticsDetail(
                owner, accountId, "vid_quiet", start, end
        );
        assertThat(quiet.startDate()).isEqualTo(start);
        assertThat(quiet.endDate()).isEqualTo(end);
        assertThat(quiet.summary()).isEqualTo(VideoAnalyticsMetrics.empty());
        assertThat(quiet.dailyMetrics()).isEmpty();

        // Google quota 503, permission 403, and malformed 502 propagate cleanly
        when(analyticsClient.queryReport(
                "ya29.valid", "UC_OWNER", start, end,
                YouTubeVideoAnalyticsService.VIDEO_METRICS, null, null, "video==vid_quiet", null
        ))
                .thenThrow(new SocialIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, "Quota exceeded"))
                .thenThrow(new SocialIntegrationException(HttpStatus.FORBIDDEN, "Permission denied"))
                .thenThrow(new SocialIntegrationException(HttpStatus.BAD_GATEWAY, "Malformed response"));

        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(owner, accountId, "vid_quiet", start, end))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(owner, accountId, "vid_quiet", start, end))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> videoAnalyticsService.getVideoAnalyticsDetail(owner, accountId, "vid_quiet", start, end))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @Test
    void detailEndpointPerformsSingleReactive401RetryWithFreshLeaseToken() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount cached = buildAccount(
                userId, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(1800), "ya29.stale"
        );
        SocialAccount renewed = buildAccount(
                userId, accountId, "UC_OWNER", SocialConnectionStatus.ACTIVE,
                YouTubeOAuthService.YOUTUBE_SCOPES, FIXED_UTC_BOUNDARY.plusSeconds(3600), "ya29.fresh"
        );

        when(socialAccountRepository.findByIdAndUserId(accountId, userId))
                .thenReturn(Optional.of(cached))
                .thenReturn(Optional.of(cached))
                .thenReturn(Optional.of(cached))
                .thenReturn(Optional.of(renewed));
        when(socialAccountRepository.acquireRefreshLease(eq(accountId), eq(userId), eq(SocialConnectionStatus.ACTIVE), anyString(), any(), any()))
                .thenReturn(1);
        when(googleTokenClient.refreshAccessToken("1//refresh")).thenReturn(new GoogleTokenResult(
                "ya29.fresh", null, FIXED_UTC_BOUNDARY.plusSeconds(3600),
                YouTubeOAuthService.YOUTUBE_SCOPES, "Bearer"
        ));
        when(socialAccountRepository.completeRefreshWithLease(
                eq(accountId), eq(userId), anyString(), anyString(), any(), any(), any(), eq(SocialConnectionStatus.ACTIVE), any()
        )).thenReturn(1);

        when(videoClient.fetchVideosMetadata("ya29.stale", List.of("vid_1")))
                .thenThrow(new GoogleAuthorizationRevokedException());
        when(videoClient.fetchVideosMetadata("ya29.fresh", List.of("vid_1")))
                .thenReturn(List.of(new VideoMetadata("vid_1", "UC_OWNER", "Recovered", "", null, null, 20L, "public")));
        when(analyticsClient.queryReport(
                eq("ya29.fresh"), eq("UC_OWNER"), any(), any(), anyString(), isNull(), isNull(), eq("video==vid_1"), isNull()
        )).thenReturn(new AnalyticsReportTable(List.of()));
        when(analyticsClient.queryReport(
                eq("ya29.fresh"), eq("UC_OWNER"), any(), any(), anyString(), eq("day"), eq("day"), eq("video==vid_1"), isNull()
        )).thenReturn(new AnalyticsReportTable(List.of()));

        VideoAnalyticsDetailResponse recovered = videoAnalyticsService.getVideoAnalyticsDetail(
                userId, accountId, "vid_1", null, null
        );
        assertThat(recovered.video().title()).isEqualTo("Recovered");
        verify(googleTokenClient).refreshAccessToken("1//refresh");
    }

    private SocialAccount buildAccount(
            UUID userId,
            UUID accountId,
            String channelId,
            SocialConnectionStatus status,
            String scopes,
            Instant expiresAt
    ) {
        return buildAccount(userId, accountId, channelId, status, scopes, expiresAt, "ya29.valid");
    }

    private SocialAccount buildAccount(
            UUID userId,
            UUID accountId,
            String channelId,
            SocialConnectionStatus status,
            String scopes,
            Instant expiresAt,
            String rawAccessToken
    ) {
        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId(channelId);
        account.setExternalAccountName("Just Being Gaurav");
        account.setExternalAccountUrl("https://www.youtube.com/channel/" + channelId);
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt(rawAccessToken));
        account.setEncryptedRefreshToken(tokenEncryptionService.encrypt("1//refresh"));
        account.setTokenExpiresAt(expiresAt);
        account.setGrantedScopes(scopes);
        account.setStatus(status);
        return account;
    }
}
