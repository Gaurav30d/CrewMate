package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidBrandBrainAnalysisRequestException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.dto.AnalyzeBrandBrainRequest;
import com.crewmate.aigen.dto.AnalyzeBrandBrainResponse;
import com.crewmate.aigen.dto.BrandBrainAttributeDto;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.BrandBrainConfidence;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.BrandBrainReviewStatus;
import com.crewmate.aigen.dto.BrandBrainSource;
import com.crewmate.aigen.dto.CreatorProfileContextDto;
import com.crewmate.aigen.dto.GeneratedBrandBrainAnalysis;
import com.crewmate.aigen.dto.GeneratedBrandBrainAttribute;
import com.crewmate.aigen.dto.PersistedBrandBrainDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto.AnalyzedVideoDto;
import com.crewmate.aigen.dto.SaveBrandBrainSnapshotDto;
import com.crewmate.aigen.dto.SocialAccountDto;
import com.crewmate.aigen.dto.YouTubeMetricSummaryDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class BrandBrainAnalyzerServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-14T18:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate EXPECTED_END_DATE = LocalDate.of(2026, 12, 12);
    private static final LocalDate EXPECTED_START_DATE = LocalDate.of(2026, 11, 15);
    private static final String CHANNEL_ID = "UCNUgKxna_dfRFRh4E0nse_Q";
    private static final String CHANNEL_NAME = "Just Being Gaurav";
    private static final ObjectMapper JSON_MAPPER = JsonMapper.builder().build();

    private UserBrandClient userBrandClient;
    private SocialAnalyticsClient socialAnalyticsClient;
    private BrandBrainFingerprintCalculator fingerprintCalculator;
    private ChatModel chatModel;
    private BrandBrainAnalyzerService service;

    @BeforeEach
    void setUp() {
        userBrandClient = mock(UserBrandClient.class);
        socialAnalyticsClient = mock(SocialAnalyticsClient.class);
        fingerprintCalculator = new BrandBrainFingerprintCalculator();
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());

        service = new BrandBrainAnalyzerService(
                userBrandClient,
                socialAnalyticsClient,
                fingerprintCalculator,
                new BrandBrainPromptBuilder(),
                new BrandBrainAnalysisValidator(),
                ChatClient.create(chatModel),
                FIXED_CLOCK
        );
    }

    @Test
    void singlePageHappyPathSkipsUnnecessaryPageTwoUsesCurrentRunCountAndPersistsSnapshot(CapturedOutput logs)
            throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.creator-jwt-secret";

        CreatorProfileContextDto profile = sampleProfile();
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, profile));
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));

        List<YouTubeVideoAnalyticsItemDto> page1Videos = List.of(
                publicVideo("  vid-1 ", "Spring Boot Intro", null),
                publicVideo("vid-2", "College Vlog", "Day in college"),
                publicVideo("vid-3", "Placement Prep", "DSA & Java"),
                publicVideo("vid-4", "System Design", "Caching basics"),
                publicVideo("vid-5", "Extra Video", "Should stop at maxVideos=3")
        );
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                page1Videos, "PAGE_2_TOKEN", null, 18, EXPECTED_START_DATE, EXPECTED_END_DATE
        ));

        GeneratedBrandBrainAnalysis aiPayload = new GeneratedBrandBrainAnalysis(
                "Channel covers backend engineering, placements, and college vlogs.",
                List.of(
                        new GeneratedBrandBrainAttribute(
                                BrandBrainAttributeType.PILLAR,
                                "Java & Spring Engineering",
                                "Backend tutorials grounded in recent uploads.",
                                BrandBrainConfidence.HIGH,
                                false,
                                "Observed in vid-1",
                                List.of("vid-1")
                        ),
                        new GeneratedBrandBrainAttribute(
                                BrandBrainAttributeType.AUDIENCE_HYPOTHESIS,
                                "CS Students & Junior Developers",
                                "Hypothesis inferred from placement and college titles.",
                                BrandBrainConfidence.MEDIUM,
                                true,
                                "Observed in vid-2 and vid-3",
                                List.of("vid-2", "vid-3")
                        )
                ),
                List.of("Based on metadata only.")
        );
        mockGeminiJsonResponse(aiPayload);

        UUID brainId = UUID.randomUUID();
        when(userBrandClient.saveAnalyzedSnapshot(eq(userId), any(SaveBrandBrainSnapshotDto.class)))
                .thenAnswer(inv -> {
                    SaveBrandBrainSnapshotDto snapshot = inv.getArgument(1);
                    return new PersistedBrandBrainDto(
                            true,
                            brainId,
                            userId,
                            accountId,
                            CHANNEL_NAME,
                            snapshot.sourceFingerprint(),
                            snapshot.analysisSummary(),
                            snapshot.lastAnalyzedAt(),
                            snapshot.lastAnalyzedAt(),
                            snapshot.lastAnalyzedAt(),
                            List.of(
                                    persistedAttr(BrandBrainAttributeType.PILLAR, "Java & Spring Engineering",
                                            BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS, BrandBrainReviewStatus.PENDING_REVIEW),
                                    persistedAttr(BrandBrainAttributeType.AUDIENCE_HYPOTHESIS, "CS Students & Junior Developers",
                                            BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS, BrandBrainReviewStatus.PENDING_REVIEW)
                            ),
                            List.of(),
                            List.of(
                                    persistedAttr(BrandBrainAttributeType.CONTENT_GAP, "Rejected Topic",
                                            BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS, BrandBrainReviewStatus.REJECTED)
                            ),
                            // Simulate cumulative historical analyzed videos > current run (3)
                            List.of(
                                    new AnalyzedVideoDto(UUID.randomUUID(), "vid-1", "Spring Boot Intro", null, "a".repeat(64), FIXED_CLOCK.instant()),
                                    new AnalyzedVideoDto(UUID.randomUUID(), "vid-2", "College Vlog", null, "b".repeat(64), FIXED_CLOCK.instant()),
                                    new AnalyzedVideoDto(UUID.randomUUID(), "vid-3", "Placement Prep", null, "c".repeat(64), FIXED_CLOCK.instant()),
                                    new AnalyzedVideoDto(UUID.randomUUID(), "vid-old", "Historical Upload", null, "d".repeat(64), FIXED_CLOCK.instant())
                            )
                    );
                });

        AnalyzeBrandBrainResponse response = service.analyze(
                userId, new AnalyzeBrandBrainRequest(accountId, 3, false, false), jwt
        );

        assertThat(response.analysisPerformed()).isTrue();
        assertThat(response.brandBrainId()).isEqualTo(brainId);
        assertThat(response.channelId()).isEqualTo(CHANNEL_ID);
        assertThat(response.channelName()).isEqualTo(CHANNEL_NAME);
        assertThat(response.videosAnalyzedCount()).isEqualTo(3);
        assertThat(response.attributesGeneratedCount()).isEqualTo(2);
        assertThat(response.findingsByType()).containsKeys(BrandBrainAttributeType.PILLAR, BrandBrainAttributeType.AUDIENCE_HYPOTHESIS);
        assertThat(response.findingsByType()).doesNotContainKey(BrandBrainAttributeType.CONTENT_GAP);

        verify(socialAnalyticsClient, times(1))
                .fetchVideoAnalytics(eq(accountId), eq(EXPECTED_START_DATE), eq(EXPECTED_END_DATE), isNull(), eq(10), eq(jwt));
        verify(chatModel, times(1)).call(any(Prompt.class));

        ArgumentCaptor<SaveBrandBrainSnapshotDto> snapshotCaptor = ArgumentCaptor.forClass(SaveBrandBrainSnapshotDto.class);
        verify(userBrandClient).saveAnalyzedSnapshot(eq(userId), snapshotCaptor.capture());
        SaveBrandBrainSnapshotDto savedSnapshot = snapshotCaptor.getValue();
        assertThat(savedSnapshot.analyzedVideos())
                .extracting(v -> v.externalVideoId())
                .containsExactly("vid-1", "vid-2", "vid-3");
        assertThat(savedSnapshot.analyzedVideos()).allSatisfy(v -> assertThat(v.analyzedAt()).isEqualTo(FIXED_CLOCK.instant()));
        assertThat(savedSnapshot.attributes()).allSatisfy(a -> assertThat(a.source()).isEqualTo(BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS));
        assertThat(logs.getOut()).doesNotContain(jwt);
    }

    @Test
    void twoPagePaginationFiltersStubsPrivateDuplicateUnknownAndEnforcesTwoPageMax() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "two-page-jwt";

        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, null));
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));

        // Page 1 has 10 items: 4 valid public + private + stub + null + blank ID + unknown status + duplicate
        List<YouTubeVideoAnalyticsItemDto> page1 = new ArrayList<>();
        page1.add(publicVideo("vid-1", "One", null));
        page1.add(null);
        page1.add(new YouTubeVideoAnalyticsItemDto("  ", "Blank ID", null, null, Instant.now(), 60L, "public", null));
        page1.add(new YouTubeVideoAnalyticsItemDto("vid-stub", "   ", "", null, null, null, null, null));
        page1.add(videoWithPrivacy("vid-priv", "Secret Draft", "private"));
        page1.add(videoWithPrivacy("vid-unknown", "Unknown Status", "scheduled"));
        page1.add(videoWithPrivacy("vid-unlisted", "Unlisted Video", "unlisted"));
        page1.add(publicVideo("vid-2", "Two", "Second description"));
        page1.add(publicVideo("vid-1", "Duplicate One", "Should be skipped"));
        page1.add(publicVideo("vid-3", "Three", "Third"));

        // Page 2 has 4 more public videos AND another nextPageToken (must NOT fetch page 3)
        List<YouTubeVideoAnalyticsItemDto> page2 = List.of(
                publicVideo("vid-4", "Four", null),
                publicVideo("vid-5", "Five", null),
                publicVideo("vid-6", "Six", null),
                publicVideo("vid-7", "Seven", null)
        );

        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(page1, "TOKEN_PAGE_2", null, 50, EXPECTED_START_DATE, EXPECTED_END_DATE));

        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, "TOKEN_PAGE_2", 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(page2, "TOKEN_PAGE_3_IGNORED", "PREV", 50, EXPECTED_START_DATE, EXPECTED_END_DATE));

        mockGeminiJsonResponse(new GeneratedBrandBrainAnalysis(
                "Summary from filtered videos",
                List.of(new GeneratedBrandBrainAttribute(
                        BrandBrainAttributeType.COVERED_TOPIC,
                        "Topics Observed",
                        "Grounded across ordered videos",
                        BrandBrainConfidence.HIGH,
                        false,
                        "vid-1 through vid-7",
                        List.of("vid-1", "vid-4")
                )),
                List.of("Metadata only")
        ));
        when(userBrandClient.saveAnalyzedSnapshot(eq(userId), any())).thenAnswer(inv -> {
            SaveBrandBrainSnapshotDto snap = inv.getArgument(1);
            return new PersistedBrandBrainDto(
                    true, UUID.randomUUID(), userId, accountId, CHANNEL_NAME, snap.sourceFingerprint(),
                    snap.analysisSummary(), snap.lastAnalyzedAt(), snap.lastAnalyzedAt(), snap.lastAnalyzedAt(),
                    List.of(), List.of(), List.of(), List.of()
            );
        });

        // includeUnlisted=false -> unlisted excluded, yielding 7 eligible videos (3 from p1 + 4 from p2)
        AnalyzeBrandBrainResponse response = service.analyze(
                userId, new AnalyzeBrandBrainRequest(accountId, 20, false, false), jwt
        );
        assertThat(response.videosAnalyzedCount()).isEqualTo(7);

        verify(socialAnalyticsClient, times(2))
                .fetchVideoAnalytics(eq(accountId), eq(EXPECTED_START_DATE), eq(EXPECTED_END_DATE), any(), eq(10), eq(jwt));
        ArgumentCaptor<SaveBrandBrainSnapshotDto> captor = ArgumentCaptor.forClass(SaveBrandBrainSnapshotDto.class);
        verify(userBrandClient).saveAnalyzedSnapshot(eq(userId), captor.capture());
        assertThat(captor.getValue().analyzedVideos())
                .extracting(v -> v.externalVideoId())
                .containsExactly("vid-1", "vid-2", "vid-3", "vid-4", "vid-5", "vid-6", "vid-7");

        // Now verify includeUnlisted=true includes vid-unlisted and maxVideos<20 caps cleanly
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, null));
        service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 5, true, false), jwt);
        verify(userBrandClient, times(2)).saveAnalyzedSnapshot(eq(userId), captor.capture());
        assertThat(captor.getValue().analyzedVideos())
                .extracting(v -> v.externalVideoId())
                .containsExactly("vid-1", "vid-unlisted", "vid-2", "vid-3", "vid-4");
    }

    @Test
    void unchangedFingerprintSkipsGeminiAndPersistenceAndReturnsPersistedFindingsWithNullBypass() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "noop-jwt";
        CreatorProfileContextDto profile = sampleProfile();
        List<YouTubeVideoAnalyticsItemDto> videos = List.of(
                publicVideo("vid-1", "Video One", "Desc 1"),
                publicVideo("vid-2", "Video Two", "Desc 2")
        );

        String matchingFingerprint = fingerprintCalculator.computeChannelFingerprint(profile, 20, false, videos);
        UUID existingBrainId = UUID.randomUUID();
        Instant existingTime = Instant.parse("2026-12-13T12:00:00Z");

        BrandBrainContextDto matchingContext = new BrandBrainContextDto(
                userId, profile, true, existingBrainId, accountId, CHANNEL_NAME,
                matchingFingerprint, "Context summary", existingTime, List.of(), List.of(), List.of("vid-1", "vid-2")
        );
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(matchingContext);
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(videos, null, null, 2, EXPECTED_START_DATE, EXPECTED_END_DATE));

        when(userBrandClient.fetchBrandBrain(jwt)).thenReturn(new PersistedBrandBrainDto(
                true, existingBrainId, userId, accountId, CHANNEL_NAME, matchingFingerprint,
                "Persisted summary", existingTime, existingTime, existingTime,
                List.of(persistedAttr(BrandBrainAttributeType.RECURRING_THEME, "Pending Theme",
                        BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS, BrandBrainReviewStatus.PENDING_REVIEW)),
                List.of(persistedAttr(BrandBrainAttributeType.PILLAR, "Active Pillar",
                        BrandBrainSource.CREATOR_MANUAL_EDIT, BrandBrainReviewStatus.ACCEPTED)),
                List.of(persistedAttr(BrandBrainAttributeType.CONTENT_GAP, "Rejected Gap",
                        BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS, BrandBrainReviewStatus.REJECTED)),
                List.of()
        ));

        AnalyzeBrandBrainResponse noop = service.analyze(
                userId, new AnalyzeBrandBrainRequest(accountId, null, null, false), jwt
        );

        assertThat(noop.analysisPerformed()).isFalse();
        assertThat(noop.brandBrainId()).isEqualTo(existingBrainId);
        assertThat(noop.videosAnalyzedCount()).isEqualTo(2);
        assertThat(noop.attributesGeneratedCount()).isZero();
        assertThat(noop.analysisSummary()).isEqualTo("Persisted summary");
        assertThat(noop.sourceFingerprint()).isEqualTo(matchingFingerprint);
        assertThat(noop.lastAnalyzedAt()).isEqualTo(existingTime);
        assertThat(noop.findingsByType()).containsKeys(BrandBrainAttributeType.PILLAR, BrandBrainAttributeType.RECURRING_THEME);
        assertThat(noop.findingsByType()).doesNotContainKey(BrandBrainAttributeType.CONTENT_GAP);
        assertThat(noop.limitations()).contains(BrandBrainAnalyzerService.CACHED_NOOP_LIMITATION);

        verifyNoInteractions(chatModel);
        verify(userBrandClient, never()).saveAnalyzedSnapshot(any(), any());
        verify(userBrandClient, times(1)).fetchBrandBrain(jwt);

        // forceRefresh=true bypasses matching fingerprint and calls Gemini + saveAnalyzedSnapshot
        mockGeminiJsonResponse(validOneAttributeAnalysis("vid-1"));
        when(userBrandClient.saveAnalyzedSnapshot(eq(userId), any())).thenAnswer(inv -> {
            SaveBrandBrainSnapshotDto snap = inv.getArgument(1);
            return new PersistedBrandBrainDto(
                    true, existingBrainId, userId, accountId, CHANNEL_NAME, snap.sourceFingerprint(),
                    snap.analysisSummary(), snap.lastAnalyzedAt(), existingTime, snap.lastAnalyzedAt(),
                    List.of(), List.of(), List.of(), List.of()
            );
        });

        AnalyzeBrandBrainResponse forced = service.analyze(
                userId, new AnalyzeBrandBrainRequest(accountId, 20, false, true), jwt
        );
        assertThat(forced.analysisPerformed()).isTrue();
        assertThat(forced.attributesGeneratedCount()).isEqualTo(1);
        verify(chatModel, times(1)).call(any(Prompt.class));
        verify(userBrandClient, times(1)).saveAnalyzedSnapshot(eq(userId), any());
    }

    @Test
    void manualOnlyNullFingerprintTriggersAnalysis() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "manual-brain-jwt";

        BrandBrainContextDto manualOnlyContext = new BrandBrainContextDto(
                userId, sampleProfile(), true, UUID.randomUUID(), null, null,
                null, null, null,
                List.of(persistedAttr(BrandBrainAttributeType.PILLAR, "Manual Pillar",
                        BrandBrainSource.CREATOR_MANUAL_EDIT, BrandBrainReviewStatus.ACCEPTED)),
                List.of(), List.of()
        );
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(manualOnlyContext);
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(publicVideo("vid-1", "Video", null)), null, null, 1, EXPECTED_START_DATE, EXPECTED_END_DATE
        ));
        mockGeminiJsonResponse(validOneAttributeAnalysis("vid-1"));
        when(userBrandClient.saveAnalyzedSnapshot(eq(userId), any())).thenAnswer(inv -> {
            SaveBrandBrainSnapshotDto snap = inv.getArgument(1);
            return new PersistedBrandBrainDto(
                    true, UUID.randomUUID(), userId, accountId, CHANNEL_NAME, snap.sourceFingerprint(),
                    snap.analysisSummary(), snap.lastAnalyzedAt(), snap.lastAnalyzedAt(), snap.lastAnalyzedAt(),
                    List.of(), List.of(), List.of(), List.of()
            );
        });

        AnalyzeBrandBrainResponse response = service.analyze(
                userId, new AnalyzeBrandBrainRequest(accountId, 20, false, false), jwt
        );
        assertThat(response.analysisPerformed()).isTrue();
        verify(chatModel, times(1)).call(any(Prompt.class));
        verify(userBrandClient, times(1)).saveAnalyzedSnapshot(eq(userId), any());
    }

    @Test
    void rejectsUnsupportedPlatformInactiveAccountMissingScopesAndForeignAccount() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "account-check-jwt";

        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, null));

        // 404 foreign/missing
        when(socialAnalyticsClient.fetchAccount(accountId, jwt))
                .thenThrow(new ResourceNotFoundException("Connected social account was not found"));
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(ResourceNotFoundException.class);

        // Non-YouTube -> 400 InvalidBrandBrainAnalysisRequestException
        doReturn(new SocialAccountDto(
                accountId, "INSTAGRAM", "ig-1", "IG", null, "ACTIVE",
                List.of(BrandBrainAnalyzerService.YOUTUBE_READONLY_SCOPE, BrandBrainAnalyzerService.YOUTUBE_ANALYTICS_SCOPE),
                null, null, null
        )).when(socialAnalyticsClient).fetchAccount(accountId, jwt);
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(InvalidBrandBrainAnalysisRequestException.class);

        // Inactive -> 409
        for (String status : List.of("NEEDS_REAUTH", "REVOKED", "DISCONNECTED")) {
            when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(new SocialAccountDto(
                    accountId, "YOUTUBE", CHANNEL_ID, CHANNEL_NAME, null, status,
                    List.of(BrandBrainAnalyzerService.YOUTUBE_READONLY_SCOPE, BrandBrainAnalyzerService.YOUTUBE_ANALYTICS_SCOPE),
                    null, null, null
            ));
            assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                    .isInstanceOf(AiGenerationException.class)
                    .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        }

        // Missing first scope -> 403
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(new SocialAccountDto(
                accountId, "YOUTUBE", CHANNEL_ID, CHANNEL_NAME, null, "ACTIVE",
                List.of(BrandBrainAnalyzerService.YOUTUBE_ANALYTICS_SCOPE),
                null, null, null
        ));
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        // Missing second scope -> 403
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(new SocialAccountDto(
                accountId, "YOUTUBE", CHANNEL_ID, CHANNEL_NAME, null, "ACTIVE",
                List.of(BrandBrainAnalyzerService.YOUTUBE_READONLY_SCOPE),
                null, null, null
        ));
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verify(socialAnalyticsClient, never()).fetchVideoAnalytics(any(), any(), any(), any(), anyInt(), any());
        verifyNoInteractions(chatModel);
        verify(userBrandClient, never()).saveAnalyzedSnapshot(any(), any());
    }

    @Test
    void enforcesFailureAtomicityAndSecurityGuards(CapturedOutput logs) throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "atomic-failure-jwt";

        // Auth guard
        assertThatThrownBy(() -> service.analyze(null, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, null));
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));

        // Empty eligible videos (only private & stub) -> fails before Gemini & snapshot save
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(videoWithPrivacy("p1", "Priv", "private")), null, null, 1, EXPECTED_START_DATE, EXPECTED_END_DATE
        ));
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(InvalidBrandBrainAnalysisRequestException.class);

        // Page 1 failure propagates cleanly
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenThrow(new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, "Upstream timeout"));
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        // Page 2 failure aborts without partial persistence
        doReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(publicVideo("vid-1", "One", null)), "PAGE_2", null, 20, EXPECTED_START_DATE, EXPECTED_END_DATE
        )).when(socialAnalyticsClient).fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        );
        doThrow(new AiGenerationException(HttpStatus.BAD_GATEWAY, "Page 2 failed"))
                .when(socialAnalyticsClient).fetchVideoAnalytics(
                        accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, "PAGE_2", 10, jwt
                );
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 20, false, false), jwt))
                .isInstanceOf(AiGenerationException.class);

        verifyNoInteractions(chatModel);

        // Gemini provider runtime failure
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(publicVideo("vid-1", "One", null)), null, null, 1, EXPECTED_START_DATE, EXPECTED_END_DATE
        ));
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("raw-gemini-api-key-leak"));
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(AiGenerationException.class)
                .hasMessageNotContaining("raw-gemini-api-key-leak")
                .hasMessageNotContaining(jwt);

        // Invalid Gemini output (invented video ID) -> rejected by validator without persistence
        String invalidJson = JSON_MAPPER.writeValueAsString(validOneAttributeAnalysis("fabricated-video-id"));
        doReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(invalidJson)))))
                .when(chatModel).call(any(Prompt.class));
        assertThatThrownBy(() -> service.analyze(userId, new AnalyzeBrandBrainRequest(accountId, 10, false, false), jwt))
                .isInstanceOf(AiGenerationException.class);

        verify(userBrandClient, never()).saveAnalyzedSnapshot(any(), any());
        assertThat(logs.getOut()).doesNotContain(jwt);
        assertThat(logs.getOut()).doesNotContain("raw-gemini-api-key-leak");
    }

    private void mockGeminiJsonResponse(GeneratedBrandBrainAnalysis analysis) throws Exception {
        String json = JSON_MAPPER.writeValueAsString(analysis);
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
    }

    private GeneratedBrandBrainAnalysis validOneAttributeAnalysis(String citedVideoId) {
        return new GeneratedBrandBrainAnalysis(
                "Concise summary based on metadata.",
                List.of(new GeneratedBrandBrainAttribute(
                        BrandBrainAttributeType.PILLAR,
                        "Backend Systems",
                        "Video focuses on backend systems.",
                        BrandBrainConfidence.HIGH,
                        false,
                        "Observed in " + citedVideoId,
                        List.of(citedVideoId)
                )),
                List.of("Metadata-only analysis")
        );
    }

    private CreatorProfileContextDto sampleProfile() {
        return new CreatorProfileContextDto(
                "Software engineer & creator",
                "Software Engineering",
                "English",
                "Backend developers",
                List.of("Spring Boot", "System Design"),
                "Clear and practical",
                "Prefer concrete code examples",
                Instant.parse("2026-12-10T10:00:00Z")
        );
    }

    private BrandBrainContextDto emptyContext(UUID userId, CreatorProfileContextDto profile) {
        return new BrandBrainContextDto(
                userId, profile, false, null, null, null, null, null, null,
                List.of(), List.of(), List.of()
        );
    }

    private SocialAccountDto activeYouTubeAccount(UUID accountId) {
        return new SocialAccountDto(
                accountId,
                "YOUTUBE",
                CHANNEL_ID,
                CHANNEL_NAME,
                "https://www.youtube.com/channel/" + CHANNEL_ID,
                "ACTIVE",
                List.of(
                        BrandBrainAnalyzerService.YOUTUBE_READONLY_SCOPE,
                        BrandBrainAnalyzerService.YOUTUBE_ANALYTICS_SCOPE
                ),
                Instant.parse("2026-12-15T12:00:00Z"),
                Instant.parse("2026-12-01T10:00:00Z"),
                Instant.parse("2026-12-10T10:00:00Z")
        );
    }

    private YouTubeVideoAnalyticsItemDto publicVideo(String id, String title, String description) {
        return new YouTubeVideoAnalyticsItemDto(
                id,
                title,
                description,
                "https://img.example/" + id + ".jpg",
                Instant.parse("2026-12-05T10:00:00Z"),
                300L,
                "public",
                new YouTubeMetricSummaryDto(100, 200, 120, 10, 2, 1, 1, 0)
        );
    }

    private YouTubeVideoAnalyticsItemDto videoWithPrivacy(String id, String title, String privacyStatus) {
        return new YouTubeVideoAnalyticsItemDto(
                id,
                title,
                "Desc",
                null,
                Instant.parse("2026-12-05T10:00:00Z"),
                240L,
                privacyStatus,
                null
        );
    }

    private BrandBrainAttributeDto persistedAttr(
            BrandBrainAttributeType type,
            String label,
            BrandBrainSource source,
            BrandBrainReviewStatus status
    ) {
        return new BrandBrainAttributeDto(
                UUID.randomUUID(),
                type,
                label,
                "Persisted description",
                BrandBrainConfidence.HIGH,
                type == BrandBrainAttributeType.AUDIENCE_HYPOTHESIS,
                "Persisted evidence",
                source,
                status,
                "a".repeat(64),
                FIXED_CLOCK.instant(),
                FIXED_CLOCK.instant()
        );
    }
}
