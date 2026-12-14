package com.crewmate.social.controller;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.repository.SocialAccountRepository;
import com.crewmate.social.service.GoogleTokenClient;
import com.crewmate.social.service.YouTubeAnalyticsClient;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsReportTable;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsRow;
import com.crewmate.social.service.YouTubeAnalyticsService;
import com.crewmate.social.service.YouTubeOAuthService;
import com.crewmate.social.service.YouTubeVideoClient;
import com.crewmate.social.service.YouTubeVideoClient.PlaylistVideoPage;
import com.crewmate.social.service.YouTubeVideoClient.VideoMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class YouTubeAnalyticsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SocialAccountRepository socialAccountRepository;

    @Autowired
    private TokenEncryptionService tokenEncryptionService;

    @MockitoBean
    private GoogleTokenClient googleTokenClient;

    @MockitoBean
    private YouTubeAnalyticsClient youTubeAnalyticsClient;

    @MockitoBean
    private YouTubeVideoClient youTubeVideoClient;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        socialAccountRepository.deleteAll();
        reset(googleTokenClient, youTubeAnalyticsClient, youTubeVideoClient);

        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void returnsUnauthorizedWhenJwtIsMissing() throws Exception {
        mockMvc.perform(get("/api/integrations/accounts/" + UUID.randomUUID() + "/analytics/channel"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void returnsChannelAnalyticsWithoutExposingTokensOrUserId(CapturedOutput logs) throws Exception {
        UUID userId = UUID.randomUUID();
        String rawAccess = "ya29.live-analytics-secret";
        String rawRefresh = "1//live-refresh-secret";
        SocialAccount account = saveAccount(
                userId, "UC_GAURAV", "Just Being Gaurav", rawAccess, rawRefresh,
                Instant.now().plusSeconds(1800), SocialConnectionStatus.ACTIVE, YouTubeOAuthService.YOUTUBE_SCOPES
        );

        AnalyticsRow aggregateRow = AnalyticsRow.of(
                Map.of(
                        "views", 0, "estimatedMinutesWatched", 1, "averageViewDuration", 2,
                        "likes", 3, "comments", 4, "shares", 5, "subscribersGained", 6, "subscribersLost", 7
                ),
                List.of(12500, 18400, 88.4, 910, 62, 31, 140, 12)
        );
        AnalyticsRow day1 = AnalyticsRow.of(
                Map.of(
                        "day", 0, "views", 1, "estimatedMinutesWatched", 2, "averageViewDuration", 3,
                        "likes", 4, "comments", 5, "shares", 6, "subscribersGained", 7, "subscribersLost", 8
                ),
                List.of("2026-12-01", 500, 750, 90, 40, 3, 1, 7, 1)
        );
        AnalyticsRow day2 = AnalyticsRow.of(
                Map.of(
                        "day", 0, "views", 1, "estimatedMinutesWatched", 2, "averageViewDuration", 3,
                        "likes", 4, "comments", 5, "shares", 6, "subscribersGained", 7, "subscribersLost", 8
                ),
                List.of("2026-12-02", 800, 1200, 92, 65, 5, 2, 10, 0)
        );

        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 10);

        when(youTubeAnalyticsClient.queryChannelReport(
                rawAccess, "UC_GAURAV", start, end, YouTubeAnalyticsService.CHANNEL_METRICS, null, null
        )).thenReturn(new AnalyticsReportTable(List.of(aggregateRow)));
        when(youTubeAnalyticsClient.queryChannelReport(
                rawAccess, "UC_GAURAV", start, end, YouTubeAnalyticsService.CHANNEL_METRICS, "day", "day"
        )).thenReturn(new AnalyticsReportTable(List.of(day2, day1)));

        MvcResult result = mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/channel")
                        .queryParam("startDate", "2026-12-01")
                        .queryParam("endDate", "2026-12-10")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(account.getId().toString()))
                .andExpect(jsonPath("$.channelId").value("UC_GAURAV"))
                .andExpect(jsonPath("$.channelName").value("Just Being Gaurav"))
                .andExpect(jsonPath("$.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.endDate").value("2026-12-10"))
                .andExpect(jsonPath("$.summary.views").value(12500))
                .andExpect(jsonPath("$.summary.estimatedMinutesWatched").value(18400))
                .andExpect(jsonPath("$.summary.averageViewDurationSeconds").value(88))
                .andExpect(jsonPath("$.summary.likes").value(910))
                .andExpect(jsonPath("$.summary.comments").value(62))
                .andExpect(jsonPath("$.summary.shares").value(31))
                .andExpect(jsonPath("$.summary.subscribersGained").value(140))
                .andExpect(jsonPath("$.summary.subscribersLost").value(12))
                .andExpect(jsonPath("$.dailyMetrics.length()").value(2))
                .andExpect(jsonPath("$.dailyMetrics[0].date").value("2026-12-01"))
                .andExpect(jsonPath("$.dailyMetrics[1].date").value("2026-12-02"))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(
                rawAccess,
                rawRefresh,
                account.getEncryptedAccessToken(),
                account.getEncryptedRefreshToken(),
                userId.toString()
        );
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(rawAccess, rawRefresh);
    }

    @Test
    void validatesDatesForeignAccountsScopesRevocationAndUpstreamErrors() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        SocialAccount activeAccount = saveAccount(
                owner, "UC_ACTIVE", "Active Channel", "ya29.expired", "1//refresh-revoked",
                Instant.now().minusSeconds(60), SocialConnectionStatus.ACTIVE, YouTubeOAuthService.YOUTUBE_SCOPES
        );

        // Invalid date format and startDate > endDate
        mockMvc.perform(get("/api/integrations/accounts/" + activeAccount.getId() + "/analytics/channel")
                        .queryParam("startDate", "bad-date")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/integrations/accounts/" + activeAccount.getId() + "/analytics/channel")
                        .queryParam("startDate", "2026-12-10")
                        .queryParam("endDate", "2026-12-01")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());

        // 366 inclusive days returns 400
        mockMvc.perform(get("/api/integrations/accounts/" + activeAccount.getId() + "/analytics/channel")
                        .queryParam("startDate", "2025-12-01")
                        .queryParam("endDate", "2026-12-01")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());

        // Foreign account returns 404
        mockMvc.perform(get("/api/integrations/accounts/" + activeAccount.getId() + "/analytics/channel")
                        .header("Authorization", "Bearer " + createToken(stranger)))
                .andExpect(status().isNotFound());

        // Missing analytics scope returns 403
        SocialAccount noAnalyticsScope = saveAccount(
                owner, "UC_LIMITED", "Limited Scope", "ya29.valid", "1//refresh",
                Instant.now().plusSeconds(1800), SocialConnectionStatus.ACTIVE,
                "https://www.googleapis.com/auth/youtube.readonly"
        );
        mockMvc.perform(get("/api/integrations/accounts/" + noAnalyticsScope.getId() + "/analytics/channel")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isForbidden());

        // Temporary upstream 502 keeps ACTIVE status
        when(googleTokenClient.refreshAccessToken("1//refresh-revoked"))
                .thenThrow(new SocialIntegrationException(HttpStatus.BAD_GATEWAY, "Failed to refresh token"));
        mockMvc.perform(get("/api/integrations/accounts/" + activeAccount.getId() + "/analytics/channel")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadGateway());
        assertThat(socialAccountRepository.findById(activeAccount.getId()).orElseThrow().getStatus())
                .isEqualTo(SocialConnectionStatus.ACTIVE);

        // Revoked refresh token returns 409 and marks NEEDS_REAUTH
        doThrow(new GoogleAuthorizationRevokedException())
                .when(googleTokenClient).refreshAccessToken("1//refresh-revoked");
        mockMvc.perform(get("/api/integrations/accounts/" + activeAccount.getId() + "/analytics/channel")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("YouTube authorization has expired or been revoked. Please reconnect your account."));
        assertThat(socialAccountRepository.findById(activeAccount.getId()).orElseThrow().getStatus())
                .isEqualTo(SocialConnectionStatus.NEEDS_REAUTH);
    }

    @Test
    void expiredAccessTokenAutomaticallyRefreshesBeforeQueryingAnalytics() throws Exception {
        UUID userId = UUID.randomUUID();
        SocialAccount account = saveAccount(
                userId, "UC_EXPIRED", "Renewed Channel", "ya29.old", "1//valid-refresh",
                Instant.now().minusSeconds(120), SocialConnectionStatus.ACTIVE, YouTubeOAuthService.YOUTUBE_SCOPES
        );

        when(googleTokenClient.refreshAccessToken("1//valid-refresh"))
                .thenReturn(new GoogleTokenResult(
                        "ya29.new-analytics-access", null, Instant.now().plusSeconds(3600),
                        YouTubeOAuthService.YOUTUBE_SCOPES, "Bearer"
                ));
        when(youTubeAnalyticsClient.queryChannelReport(
                eq("ya29.new-analytics-access"), eq("UC_EXPIRED"), any(), any(),
                eq(YouTubeAnalyticsService.CHANNEL_METRICS), isNull(), isNull()
        )).thenReturn(new AnalyticsReportTable(List.of()));
        when(youTubeAnalyticsClient.queryChannelReport(
                eq("ya29.new-analytics-access"), eq("UC_EXPIRED"), any(), any(),
                eq(YouTubeAnalyticsService.CHANNEL_METRICS), eq("day"), eq("day")
        )).thenReturn(new AnalyticsReportTable(List.of()));

        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/channel")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channelId").value("UC_EXPIRED"))
                .andExpect(jsonPath("$.summary.views").value(0))
                .andExpect(jsonPath("$.dailyMetrics").isEmpty());

        SocialAccount updated = socialAccountRepository.findById(account.getId()).orElseThrow();
        assertThat(tokenEncryptionService.decrypt(updated.getEncryptedAccessToken()))
                .isEqualTo("ya29.new-analytics-access");
        assertThat(tokenEncryptionService.decrypt(updated.getEncryptedRefreshToken()))
                .isEqualTo("1//valid-refresh");
    }

    @Test
    void listsVideoAnalyticsPreservingPlaylistOrderFillingZeroActivityAndEnforcingValidation(CapturedOutput logs)
            throws Exception {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        String rawAccess = "ya29.video-list-secret";
        String rawRefresh = "1//video-list-refresh";
        SocialAccount account = saveAccount(
                owner, "UC_GAURAV", "Just Being Gaurav", rawAccess, rawRefresh,
                Instant.now().plusSeconds(1800), SocialConnectionStatus.ACTIVE, YouTubeOAuthService.YOUTUBE_SCOPES
        );

        // Missing JWT -> 401
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos"))
                .andExpect(status().isUnauthorized());

        // Cross-user access -> 404
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos")
                        .header("Authorization", "Bearer " + createToken(stranger)))
                .andExpect(status().isNotFound());

        // Invalid date range & invalid page size -> 400
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos")
                        .queryParam("startDate", "2026-12-10")
                        .queryParam("endDate", "2026-12-01")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos")
                        .queryParam("size", "11")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());

        // Authenticated paginated video analytics request
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 10);
        when(youTubeVideoClient.resolveUploadsPlaylistId(rawAccess, "UC_GAURAV")).thenReturn("UU_GAURAV");
        when(youTubeVideoClient.listUploadedVideos(rawAccess, "UU_GAURAV", 5, "CAUQAA"))
                .thenReturn(new PlaylistVideoPage(List.of("vid_1", "vid_2"), "NEXT_CURSOR", "PREV_CURSOR", 18));
        when(youTubeVideoClient.fetchVideosMetadata(rawAccess, List.of("vid_1", "vid_2")))
                .thenReturn(List.of(
                        new VideoMetadata("vid_2", "UC_GAURAV", "Older Video", "Desc 2",
                                Instant.parse("2026-11-28T08:00:00Z"), "https://img/vid_2.jpg", 120L, "public"),
                        new VideoMetadata("vid_1", "UC_GAURAV", "Newest Video", "Desc 1",
                                Instant.parse("2026-12-03T12:00:00Z"), "https://img/vid_1.jpg", 45L, "public")
                ));
        AnalyticsRow vid2Stats = AnalyticsRow.of(
                Map.of(
                        "video", 0, "views", 1, "estimatedMinutesWatched", 2, "averageViewDuration", 3,
                        "likes", 4, "comments", 5, "shares", 6, "subscribersGained", 7, "subscribersLost", 8
                ),
                List.of("vid_2", 1400, 2100, 90.4, 75, 8, 4, 12, 1)
        );
        when(youTubeAnalyticsClient.queryReport(
                rawAccess,
                "UC_GAURAV",
                start,
                end,
                YouTubeAnalyticsService.CHANNEL_METRICS,
                "video",
                "-views",
                "video==vid_1,vid_2",
                10
        )).thenReturn(new AnalyticsReportTable(List.of(vid2Stats)));

        MvcResult result = mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos")
                        .queryParam("startDate", "2026-12-01")
                        .queryParam("endDate", "2026-12-10")
                        .queryParam("pageToken", "CAUQAA")
                        .queryParam("size", "5")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextPageToken").value("NEXT_CURSOR"))
                .andExpect(jsonPath("$.prevPageToken").value("PREV_CURSOR"))
                .andExpect(jsonPath("$.totalResults").value(18))
                .andExpect(jsonPath("$.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.endDate").value("2026-12-10"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].videoId").value("vid_1"))
                .andExpect(jsonPath("$.items[0].title").value("Newest Video"))
                .andExpect(jsonPath("$.items[0].analytics.views").value(0))
                .andExpect(jsonPath("$.items[1].videoId").value("vid_2"))
                .andExpect(jsonPath("$.items[1].title").value("Older Video"))
                .andExpect(jsonPath("$.items[1].analytics.views").value(1400))
                .andExpect(jsonPath("$.items[1].analytics.averageViewDurationSeconds").value(90))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(
                rawAccess,
                rawRefresh,
                account.getEncryptedAccessToken(),
                account.getEncryptedRefreshToken(),
                owner.toString()
        );
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(rawAccess, rawRefresh);
    }

    @Test
    void returnsVideoAnalyticsDetailAndEnforcesOwnershipDatesAndScopes(CapturedOutput logs) throws Exception {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        String rawAccess = "ya29.video-detail-secret";
        String rawRefresh = "1//video-detail-refresh";
        SocialAccount account = saveAccount(
                owner, "UC_GAURAV", "Just Being Gaurav", rawAccess, rawRefresh,
                Instant.now().plusSeconds(1800), SocialConnectionStatus.ACTIVE, YouTubeOAuthService.YOUTUBE_SCOPES
        );

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid_detail_1"))
                .andExpect(status().isUnauthorized());

        // Foreign account / nonexistent account -> 404
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid_detail_1")
                        .header("Authorization", "Bearer " + createToken(stranger)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/integrations/accounts/" + UUID.randomUUID() + "/analytics/videos/vid_detail_1")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isNotFound());

        // Invalid date formats, reversed dates, > 365 inclusive days, invalid videoId -> 400
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid_detail_1")
                        .queryParam("startDate", "bad-date")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid_detail_1")
                        .queryParam("startDate", "2026-12-10")
                        .queryParam("endDate", "2026-12-01")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid_detail_1")
                        .queryParam("startDate", "2025-12-01")
                        .queryParam("endDate", "2026-12-01")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid1,vid2")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isBadRequest());

        // Missing scope -> 403
        SocialAccount missingDataScope = saveAccount(
                owner, "UC_ANALYTICS_ONLY", "Analytics Only", rawAccess, rawRefresh,
                Instant.now().plusSeconds(1800), SocialConnectionStatus.ACTIVE,
                "https://www.googleapis.com/auth/yt-analytics.readonly"
        );
        mockMvc.perform(get("/api/integrations/accounts/" + missingDataScope.getId() + "/analytics/videos/vid_detail_1")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isForbidden());

        // Foreign channel video -> 404
        when(youTubeVideoClient.fetchVideosMetadata(rawAccess, List.of("vid_foreign")))
                .thenReturn(List.of(new VideoMetadata(
                        "vid_foreign", "UC_ANOTHER_CREATOR", "Other Video", "", null, null, 60L, "public"
                )));
        mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid_foreign")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isNotFound());

        // Valid owned video detail response
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 10);
        when(youTubeVideoClient.fetchVideosMetadata(rawAccess, List.of("vid_detail_1")))
                .thenReturn(List.of(new VideoMetadata(
                        "vid_detail_1",
                        "UC_GAURAV",
                        "Deep Dive Short",
                        "Detailed description",
                        Instant.parse("2026-11-30T18:00:00Z"),
                        "https://img/vid_detail_1.jpg",
                        75L,
                        "public"
                )));

        AnalyticsRow aggregateRow = AnalyticsRow.of(
                Map.of(
                        "views", 0, "estimatedMinutesWatched", 1, "averageViewDuration", 2,
                        "likes", 3, "comments", 4, "shares", 5, "subscribersGained", 6, "subscribersLost", 7
                ),
                List.of(3200, 4100, 58.6, 210, 18, 9, 34, 2)
        );
        AnalyticsRow day1 = AnalyticsRow.of(
                Map.of(
                        "day", 0, "views", 1, "estimatedMinutesWatched", 2, "averageViewDuration", 3,
                        "likes", 4, "comments", 5, "shares", 6, "subscribersGained", 7, "subscribersLost", 8
                ),
                List.of("2026-12-01", 1200, 1500, 55, 80, 7, 3, 14, 1)
        );
        AnalyticsRow day2 = AnalyticsRow.of(
                Map.of(
                        "day", 0, "views", 1, "estimatedMinutesWatched", 2, "averageViewDuration", 3,
                        "likes", 4, "comments", 5, "shares", 6, "subscribersGained", 7, "subscribersLost", 8
                ),
                List.of("2026-12-02", 2000, 2600, 62, 130, 11, 6, 20, -1)
        );

        when(youTubeAnalyticsClient.queryReport(
                rawAccess, "UC_GAURAV", start, end,
                YouTubeAnalyticsService.CHANNEL_METRICS, null, null, "video==vid_detail_1", null
        )).thenReturn(new AnalyticsReportTable(List.of(aggregateRow)));
        when(youTubeAnalyticsClient.queryReport(
                rawAccess, "UC_GAURAV", start, end,
                YouTubeAnalyticsService.CHANNEL_METRICS, "day", "day", "video==vid_detail_1", null
        )).thenReturn(new AnalyticsReportTable(List.of(day2, day1)));

        MvcResult result = mockMvc.perform(get("/api/integrations/accounts/" + account.getId() + "/analytics/videos/vid_detail_1")
                        .queryParam("startDate", "2026-12-01")
                        .queryParam("endDate", "2026-12-10")
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(account.getId().toString()))
                .andExpect(jsonPath("$.channelId").value("UC_GAURAV"))
                .andExpect(jsonPath("$.channelName").value("Just Being Gaurav"))
                .andExpect(jsonPath("$.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.endDate").value("2026-12-10"))
                .andExpect(jsonPath("$.video.videoId").value("vid_detail_1"))
                .andExpect(jsonPath("$.video.title").value("Deep Dive Short"))
                .andExpect(jsonPath("$.video.durationSeconds").value(75))
                .andExpect(jsonPath("$.summary.views").value(3200))
                .andExpect(jsonPath("$.summary.averageViewDurationSeconds").value(59))
                .andExpect(jsonPath("$.dailyMetrics.length()").value(2))
                .andExpect(jsonPath("$.dailyMetrics[0].date").value("2026-12-01"))
                .andExpect(jsonPath("$.dailyMetrics[1].date").value("2026-12-02"))
                .andExpect(jsonPath("$.dailyMetrics[1].subscribersLost").value(-1))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(
                rawAccess,
                rawRefresh,
                account.getEncryptedAccessToken(),
                account.getEncryptedRefreshToken(),
                owner.toString()
        );
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(rawAccess, rawRefresh);
    }

    private SocialAccount saveAccount(
            UUID userId,
            String externalId,
            String name,
            String rawAccessToken,
            String rawRefreshToken,
            Instant expiresAt,
            SocialConnectionStatus status,
            String scopes
    ) {
        SocialAccount account = new SocialAccount();
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId(externalId);
        account.setExternalAccountName(name);
        account.setExternalAccountUrl("https://www.youtube.com/channel/" + externalId);
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt(rawAccessToken));
        account.setEncryptedRefreshToken(tokenEncryptionService.encryptNullable(rawRefreshToken));
        account.setTokenExpiresAt(expiresAt);
        account.setGrantedScopes(scopes);
        account.setStatus(status);
        return socialAccountRepository.saveAndFlush(account);
    }

    private String createToken(UUID userId) {
        Instant now = Instant.now();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtIssuer)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .subject(userId.toString())
                .claim("email", "creator@example.com")
                .build();
        return testJwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
