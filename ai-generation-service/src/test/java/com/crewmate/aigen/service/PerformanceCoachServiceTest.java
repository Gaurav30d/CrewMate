package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidAnalyticsRequestException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.dto.MonthlyChannelAnalyticsComparisonDto;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;
import com.crewmate.aigen.dto.PerformanceCoachRequest;
import com.crewmate.aigen.dto.PerformanceCoachResponse;
import com.crewmate.aigen.dto.PerformanceTrend;
import com.crewmate.aigen.dto.YouTubeChannelAnalyticsDto;
import com.crewmate.aigen.dto.YouTubeDailyMetricDto;
import com.crewmate.aigen.dto.YouTubeMetricSummaryDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PerformanceCoachServiceTest {

    private static final Clock FIXED_DEC_14_CLOCK =
            Clock.fixed(Instant.parse("2026-12-14T18:00:00Z"), ZoneOffset.UTC);

    private SocialAnalyticsClient socialAnalyticsClient;
    private ChatModel chatModel;
    private PerformanceCoachService service;

    @BeforeEach
    void setUp() {
        socialAnalyticsClient = mock(SocialAnalyticsClient.class);
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        service = new PerformanceCoachService(
                socialAnalyticsClient,
                ChatClient.create(chatModel),
                new PerformanceCoachPromptBuilder(),
                FIXED_DEC_14_CLOCK
        );
    }

    @Test
    void analyzesCurrentMonthWithDeterministicComparisonsSingleGeminiCallAndPreservedNegatives() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "caller-jwt";
        MonthlyComparisonWindow expectedWindow = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_DEC_14_CLOCK);

        MonthlyChannelAnalyticsComparisonDto comparison = sampleComparison(
                accountId,
                expectedWindow,
                new YouTubeMetricSummaryDto(18500, 29400, 95, 1240, 88, 42, 170, -3),
                new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)
        );
        YouTubeVideoAnalyticsPageDto videos = new YouTubeVideoAnalyticsPageDto(
                List.of(new YouTubeVideoAnalyticsItemDto(
                        "vid_1",
                        "Outbox Deep Dive",
                        "Transactional outbox explanation",
                        "https://img/vid1.jpg",
                        Instant.parse("2026-12-03T10:00:00Z"),
                        45L,
                        "public",
                        new YouTubeMetricSummaryDto(4500, 3200, 42, 310, 22, 12, 40, -1)
                )),
                "NEXT_PAGE_TOKEN",
                null,
                18,
                expectedWindow.currentStartDate(),
                expectedWindow.currentEndDate()
        );

        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, expectedWindow, jwt))
                .thenReturn(comparison);
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId,
                expectedWindow.currentStartDate(),
                expectedWindow.currentEndDate(),
                10,
                jwt
        )).thenReturn(videos);
        mockGeminiResponse(validCoachPayload("IMPROVED"));

        PerformanceCoachResponse response = service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, null),
                jwt
        );

        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.channelName()).isEqualTo("Just Being Gaurav");
        assertThat(response.selectedMonth()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(response.currentPeriod().startDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(response.currentPeriod().endDate()).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(response.previousPeriod().startDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(response.previousPeriod().endDate()).isEqualTo(LocalDate.of(2026, 11, 12));
        assertThat(response.performanceAssessment().trend()).isEqualTo(PerformanceTrend.IMPROVED);
        assertThat(response.strengths()).hasSize(2);
        assertThat(response.improvementOpportunities()).hasSize(1);
        assertThat(response.recommendations()).hasSize(5);
        assertThat(response.nextVideoIdeas()).hasSize(3);
        assertThat(response.analysisLimitations()).hasSize(2);

        verify(socialAnalyticsClient).fetchChannelAnalyticsComparison(accountId, expectedWindow, jwt);
        verify(socialAnalyticsClient).fetchVideoAnalytics(
                accountId,
                expectedWindow.currentStartDate(),
                expectedWindow.currentEndDate(),
                10,
                jwt
        );
        verifyNoMoreInteractions(socialAnalyticsClient);

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(1)).call(promptCaptor.capture());
        String fullPrompt = promptCaptor.getValue().getContents();
        assertThat(fullPrompt)
                .contains("deterministicTrend: IMPROVED")
                .contains("views: current=18500, previous=12000, absoluteDifference=+6500, percentageDifference=+54.17%")
                .contains("subscribersLost=-3")
                .contains("subscribersLost=-1")
                .contains("Outbox Deep Dive")
                .contains("uploads playlist order only")
                .contains("Correlation does not establish causation")
                .contains("An increase in averageViewDurationSeconds must NOT automatically be described as improved audience retention")
                .contains("Consider reviewing retention curves in YouTube Studio to identify where viewers drop off.");
    }

    @Test
    void analyzesSelectedMonthWithStableAndMixedDeterministicTrendsAndEmptyVideoList() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "caller-jwt";
        YearMonth oct2026 = YearMonth.of(2026, 10);
        MonthlyComparisonWindow expectedWindow = MonthlyComparisonDateResolver.resolveForMonth(FIXED_DEC_14_CLOCK, oct2026);
        YouTubeVideoAnalyticsPageDto emptyVideoPage = new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, expectedWindow.currentStartDate(), expectedWindow.currentEndDate()
        );

        // STABLE when views & watch time stay within ±2.0%
        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, expectedWindow, jwt))
                .thenReturn(sampleComparison(
                        accountId,
                        expectedWindow,
                        new YouTubeMetricSummaryDto(12100, 19400, 92, 825, 55, 21, 110, 9),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)
                ));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, expectedWindow.currentStartDate(), expectedWindow.currentEndDate(), 10, jwt
        )).thenReturn(emptyVideoPage);
        mockGeminiResponse(validCoachPayload("STABLE"));

        PerformanceCoachResponse stableResponse = service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, oct2026),
                jwt
        );
        assertThat(stableResponse.selectedMonth()).isEqualTo(oct2026);
        assertThat(stableResponse.performanceAssessment().trend()).isEqualTo(PerformanceTrend.STABLE);
        assertThat(stableResponse.recommendations()).hasSize(5);
        assertThat(stableResponse.nextVideoIdeas()).hasSize(3);

        // MIXED when views rise (+25%) while watch time drops (-28.21%)
        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, expectedWindow, jwt))
                .thenReturn(sampleComparison(
                        accountId,
                        expectedWindow,
                        new YouTubeMetricSummaryDto(15000, 14000, 56, 820, 55, 21, 110, 9),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)
                ));
        mockGeminiResponse(validCoachPayload("MIXED"));

        PerformanceCoachResponse mixedResponse = service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, oct2026),
                jwt
        );
        assertThat(mixedResponse.performanceAssessment().trend()).isEqualTo(PerformanceTrend.MIXED);
    }

    @Test
    void detectsInsufficientAnalyticsAcrossZeroDailyRowsZeroVideosAndSingleMetricBaseline() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "caller-jwt";
        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_DEC_14_CLOCK);

        YouTubeMetricSummaryDto zero = YouTubeMetricSummaryDto.empty();
        YouTubeDailyMetricDto zeroDay = new YouTubeDailyMetricDto(window.currentStartDate(), 0, 0, 0, 0, 0, 0, 0, 0);
        MonthlyChannelAnalyticsComparisonDto zeroFilledComparison = new MonthlyChannelAnalyticsComparisonDto(
                window,
                new YouTubeChannelAnalyticsDto(accountId, "UC_ZERO", "Zero Channel", window.currentStartDate(), window.currentEndDate(), zero, List.of(zeroDay)),
                new YouTubeChannelAnalyticsDto(accountId, "UC_ZERO", "Zero Channel", window.previousStartDate(), window.previousEndDate(), zero, List.of(zeroDay))
        );
        YouTubeVideoAnalyticsPageDto zeroVideos = new YouTubeVideoAnalyticsPageDto(
                List.of(
                        new YouTubeVideoAnalyticsItemDto("vid_null", "No Analytics", null, null, Instant.now(), 30L, "public", null),
                        new YouTubeVideoAnalyticsItemDto("vid_zero", "Zero Analytics", null, null, Instant.now(), 30L, "public", zero)
                ),
                null, null, 2, window.currentStartDate(), window.currentEndDate()
        );

        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, jwt)).thenReturn(zeroFilledComparison);
        when(socialAnalyticsClient.fetchVideoAnalytics(accountId, window.currentStartDate(), window.currentEndDate(), 10, jwt))
                .thenReturn(zeroVideos);

        mockGeminiResponse(validInsufficientDataPayload());
        PerformanceCoachResponse response = service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, null),
                jwt
        );
        assertThat(response.performanceAssessment().trend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
        assertThat(response.strengths()).isEmpty();
        assertThat(response.analysisLimitations()).isNotEmpty();

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(1)).call(promptCaptor.capture());
        assertThat(promptCaptor.getValue().getContents())
                .contains("analyticsAvailabilityStatus: NO_ACTIVITY")
                .contains("deterministicTrend: INSUFFICIENT_DATA");

        // Contradictory IMPROVED verdict when zero analytics exist must be rejected
        mockGeminiResponse(validCoachPayload("IMPROVED"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), jwt))
                .isInstanceOf(AiGenerationException.class);

        // Activity in only one secondary metric (likes=5) -> INSUFFICIENT_COMPARISON_BASELINE -> INSUFFICIENT_DATA
        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, jwt))
                .thenReturn(sampleComparison(
                        accountId,
                        window,
                        new YouTubeMetricSummaryDto(0, 0, 0, 5, 0, 0, 0, 0),
                        zero
                ));
        mockGeminiResponse(validInsufficientDataPayload());
        PerformanceCoachResponse baselineMissing = service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, null),
                jwt
        );
        assertThat(baselineMissing.performanceAssessment().trend()).isEqualTo(PerformanceTrend.INSUFFICIENT_DATA);
    }

    @Test
    void rejectsContradictoryGeminiTrendVerdictsEvenWhenAnalyticsAreSufficient() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_DEC_14_CLOCK);

        // Metrics strongly IMPROVED (18500 vs 12000, 29400 vs 19500), but Gemini claims DECLINED -> reject!
        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, "jwt"))
                .thenReturn(sampleComparison(
                        accountId,
                        window,
                        new YouTubeMetricSummaryDto(18500, 29400, 95, 1240, 88, 42, 170, 3),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)
                ));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                eq(accountId), eq(window.currentStartDate()), eq(window.currentEndDate()), eq(10), eq("jwt")
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, window.currentStartDate(), window.currentEndDate()
        ));

        mockGeminiResponse(validCoachPayload("DECLINED"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to generate performance coaching report. Please try again later.");

        // Gemini claims STABLE when backend computed IMPROVED -> reject!
        mockGeminiResponse(validCoachPayload("STABLE"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);
    }

    @Test
    void rejectsFutureMonthsAndPropagatesUpstreamFailuresWithoutCallingGemini() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        assertThatThrownBy(() -> service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, YearMonth.of(2027, 1)),
                "jwt"
        )).isInstanceOf(InvalidAnalyticsRequestException.class);
        verifyNoInteractions(socialAnalyticsClient, chatModel);

        assertThatThrownBy(() -> service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(null, null),
                "jwt"
        )).isInstanceOf(InvalidAnalyticsRequestException.class);
        verifyNoInteractions(socialAnalyticsClient, chatModel);

        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_DEC_14_CLOCK);
        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, "jwt"))
                .thenThrow(new ResourceNotFoundException("Connected social account was not found"));

        assertThatThrownBy(() -> service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, null),
                "jwt"
        )).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(chatModel);

        doThrow(new AiGenerationException(
                        HttpStatus.CONFLICT,
                        "Connected YouTube account is disconnected or requires reauthorization"
                ))
                .when(socialAnalyticsClient)
                .fetchChannelAnalyticsComparison(accountId, window, "jwt");

        assertThatThrownBy(() -> service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, null),
                "jwt"
        ))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verifyNoInteractions(chatModel);
    }

    @Test
    void rejectsOversizedOrUndersizedSectionsNullFieldsBlankFieldsAndMissingLimitations() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_DEC_14_CLOCK);
        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, "jwt"))
                .thenReturn(sampleComparison(
                        accountId,
                        window,
                        new YouTubeMetricSummaryDto(18500, 29400, 95, 1240, 88, 42, 170, 0),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9)
                ));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                eq(accountId), eq(window.currentStartDate()), eq(window.currentEndDate()), eq(10), eq("jwt")
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, window.currentStartDate(), window.currentEndDate()
        ));

        // Provider exception leaking sensitive API key
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Gemini API key AIzaLeakedKey999 failed"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY))
                .hasMessage("Failed to generate performance coaching report. Please try again later.")
                .hasMessageNotContaining("AIzaLeakedKey999")
                .hasMessageNotContaining("Gemini");

        // Null generated payload (empty assistant response)
        mockGeminiResponse("");
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Malformed JSON
        mockGeminiResponse("{not-valid-json");
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // More than 5 strengths (6)
        mockGeminiResponse(payloadWith(6, 1, 5, 3, "[\"Sampled 10 videos\"]"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // More than 5 improvement opportunities (6)
        mockGeminiResponse(payloadWith(1, 6, 5, 3, "[\"Sampled 10 videos\"]"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Less than 5 and more than 5 recommendations
        mockGeminiResponse(payloadWith(0, 0, 4, 3, "[\"Sampled 10 videos\"]"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);
        mockGeminiResponse(payloadWith(0, 0, 6, 3, "[\"Sampled 10 videos\"]"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Less than 3 and more than 3 video ideas
        mockGeminiResponse(payloadWith(0, 0, 5, 2, "[\"Sampled 10 videos\"]"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);
        mockGeminiResponse(payloadWith(0, 0, 5, 4, "[\"Sampled 10 videos\"]"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Missing analysisLimitations ([] on usable data)
        mockGeminiResponse(payloadWith(1, 1, 5, 3, "[]"));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Null priority in recommendation
        mockGeminiResponse("""
                {
                  "performanceAssessment": { "trend": "IMPROVED", "summary": "Good", "keyEvidence": ["Views: 18500 vs 12000"] },
                  "strengths": [],
                  "improvementOpportunities": [],
                  "recommendations": %s,
                  "nextVideoIdeas": %s,
                  "analysisLimitations": ["Sampled 10 videos"]
                }
                """.formatted(
                recommendationsJson(5).replaceFirst("\"HIGH\"", "null"),
                videoIdeasJson(3)
        ));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Blank recommendation field
        mockGeminiResponse("""
                {
                  "performanceAssessment": { "trend": "IMPROVED", "summary": "Good", "keyEvidence": ["Views: 18500 vs 12000"] },
                  "strengths": [],
                  "improvementOpportunities": [],
                  "recommendations": %s,
                  "nextVideoIdeas": %s,
                  "analysisLimitations": ["Sampled 10 videos"]
                }
                """.formatted(
                recommendationsJson(5).replaceFirst("\"Run test 1 in the next upload cycle\"", "\"   \""),
                videoIdeasJson(3)
        ));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Blank video idea field
        mockGeminiResponse("""
                {
                  "performanceAssessment": { "trend": "IMPROVED", "summary": "Good", "keyEvidence": ["Views: 18500 vs 12000"] },
                  "strengths": [],
                  "improvementOpportunities": [],
                  "recommendations": %s,
                  "nextVideoIdeas": %s,
                  "analysisLimitations": ["Sampled 10 videos"]
                }
                """.formatted(
                recommendationsJson(5),
                videoIdeasJson(3).replaceFirst("\"Opening line 1 for the viewer.\"", "\"\"")
        ));
        assertThatThrownBy(() -> service.analyzePerformance(userId, new PerformanceCoachRequest(accountId, null), "jwt"))
                .isInstanceOf(AiGenerationException.class);
    }

    @Test
    void structuredOutputSchemaMarksCoachSectionsAsRequired() {
        BeanOutputConverter<PerformanceCoachService.GeneratedCoachPayload> converter =
                new BeanOutputConverter<>(PerformanceCoachService.GeneratedCoachPayload.class);
        String schema = converter.getJsonSchema();

        assertThat(schema)
                .contains("\"performanceAssessment\"")
                .contains("\"strengths\"")
                .contains("\"improvementOpportunities\"")
                .contains("\"recommendations\"")
                .contains("\"nextVideoIdeas\"")
                .contains("\"analysisLimitations\"")
                .contains("MIXED")
                .contains("never treat averageViewDurationSeconds alone as proof of audience retention")
                .contains("frame retention suggestions as hypotheses rather than conclusions");
    }

    @Test
    void allowsGroundedRetentionSuggestionWithoutClaimingRetentionCurvesWereAnalyzed() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_DEC_14_CLOCK);

        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, "jwt"))
                .thenReturn(sampleComparison(
                        accountId,
                        window,
                        new YouTubeMetricSummaryDto(18500, 29400, 52, 1240, 88, 42, 170, 3),
                        new YouTubeMetricSummaryDto(12000, 19500, 47, 820, 55, 21, 110, 9)
                ));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                eq(accountId), eq(window.currentStartDate()), eq(window.currentEndDate()), eq(10), eq("jwt")
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, window.currentStartDate(), window.currentEndDate()
        ));

        String groundedResponse = validCoachPayload("IMPROVED")
                .replace(
                        "\"Observed primary views and watch time metrics across the equivalent windows.\"",
                        "\"Average view duration increased from 47 to 52 seconds; audience retention cannot be evaluated without retention-curve data.\""
                )
                .replace(
                        "\"Run test 1 in the next upload cycle\"",
                        "\"Consider reviewing retention curves in YouTube Studio to identify where viewers drop off.\""
                );
        mockGeminiResponse(groundedResponse);

        PerformanceCoachResponse response = service.analyzePerformance(
                userId,
                new PerformanceCoachRequest(accountId, null),
                "jwt"
        );

        assertThat(response.performanceAssessment().keyEvidence())
                .anyMatch(item -> item.contains("audience retention cannot be evaluated without retention-curve data"));
        assertThat(response.recommendations())
                .anyMatch(rec -> rec.nextStep().contains("Consider reviewing retention curves in YouTube Studio"));
    }

    private void mockGeminiResponse(String json) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
    }

    private MonthlyChannelAnalyticsComparisonDto sampleComparison(
            UUID accountId,
            MonthlyComparisonWindow window,
            YouTubeMetricSummaryDto currentSummary,
            YouTubeMetricSummaryDto previousSummary
    ) {
        YouTubeChannelAnalyticsDto current = new YouTubeChannelAnalyticsDto(
                accountId,
                "UC_GAURAV",
                "Just Being Gaurav",
                window.currentStartDate(),
                window.currentEndDate(),
                currentSummary,
                List.of(new YouTubeDailyMetricDto(
                        window.currentStartDate(),
                        currentSummary.views(),
                        currentSummary.estimatedMinutesWatched(),
                        currentSummary.averageViewDurationSeconds(),
                        currentSummary.likes(),
                        currentSummary.comments(),
                        currentSummary.shares(),
                        currentSummary.subscribersGained(),
                        currentSummary.subscribersLost()
                ))
        );
        YouTubeChannelAnalyticsDto previous = new YouTubeChannelAnalyticsDto(
                accountId,
                "UC_GAURAV",
                "Just Being Gaurav",
                window.previousStartDate(),
                window.previousEndDate(),
                previousSummary,
                List.of()
        );
        return new MonthlyChannelAnalyticsComparisonDto(window, current, previous);
    }

    private String validCoachPayload(String trend) {
        return """
                {
                  "performanceAssessment": {
                    "trend": "%s",
                    "summary": "Comparison summary grounded in supplied metrics.",
                    "keyEvidence": [
                      "Observed primary views and watch time metrics across the equivalent windows."
                    ]
                  },
                  "strengths": [
                    {
                      "title": "Primary metric baseline",
                      "explanation": "Grounded explanation based on retrieved channel summary.",
                      "supportingEvidence": "Supplied channel views and estimatedMinutesWatched."
                    },
                    {
                      "title": "Average view duration tracking",
                      "explanation": "Grounded secondary metric observation.",
                      "supportingEvidence": "Supplied averageViewDurationSeconds."
                    }
                  ],
                  "improvementOpportunities": [
                    {
                      "title": "Monitor comment engagement rate",
                      "explanation": "Testing direct viewer prompts may help evaluate comment lift.",
                      "supportingEvidence": "Observed comments relative to views.",
                      "practicalAction": "Include one specific technical question near the end of the next upload."
                    }
                  ],
                  "recommendations": %s,
                  "nextVideoIdeas": %s,
                  "analysisLimitations": [
                    "Video list contains up to 10 sampled uploads in playlist order rather than all channel videos ranked by performance.",
                    "Impressions, CTR, and retention curves were not provided."
                  ]
                }
                """.formatted(trend, recommendationsJson(5), videoIdeasJson(3));
    }

    private String validInsufficientDataPayload() {
        return """
                {
                  "performanceAssessment": {
                    "trend": "INSUFFICIENT_DATA",
                    "summary": "Insufficient primary baseline data to evaluate growth or decline.",
                    "keyEvidence": [
                      "Primary comparison baseline (views and estimatedMinutesWatched) is missing or zero."
                    ]
                  },
                  "strengths": [],
                  "improvementOpportunities": [],
                  "recommendations": %s,
                  "nextVideoIdeas": %s,
                  "analysisLimitations": [
                    "Comparison lacks sufficient non-zero baseline activity across both periods."
                  ]
                }
                """.formatted(recommendationsJson(5), videoIdeasJson(3));
    }

    private String payloadWith(int strengthCount, int oppCount, int recCount, int ideaCount, String limitationsJson) {
        return """
                {
                  "performanceAssessment": {
                    "trend": "IMPROVED",
                    "summary": "Summary",
                    "keyEvidence": ["Views: 18500 vs 12000"]
                  },
                  "strengths": %s,
                  "improvementOpportunities": %s,
                  "recommendations": %s,
                  "nextVideoIdeas": %s,
                  "analysisLimitations": %s
                }
                """.formatted(
                strengthsJson(strengthCount),
                opportunitiesJson(oppCount),
                recommendationsJson(recCount),
                videoIdeasJson(ideaCount),
                limitationsJson
        );
    }

    private String strengthsJson(int count) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                sb.append(',');
            }
            sb.append("""
                    {
                      "title": "Strength %d",
                      "explanation": "Explanation %d",
                      "supportingEvidence": "Evidence %d"
                    }
                    """.formatted(i, i, i));
        }
        sb.append(']');
        return sb.toString();
    }

    private String opportunitiesJson(int count) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                sb.append(',');
            }
            sb.append("""
                    {
                      "title": "Opportunity %d",
                      "explanation": "Explanation %d",
                      "supportingEvidence": "Evidence %d",
                      "practicalAction": "Action %d"
                    }
                    """.formatted(i, i, i, i));
        }
        sb.append(']');
        return sb.toString();
    }

    private String recommendationsJson(int count) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                sb.append(',');
            }
            sb.append("""
                    {
                      "title": "Recommendation %d",
                      "description": "Actionable step %d grounded in observed channel metrics.",
                      "reason": "Observed activity pattern %d may indicate a worthwhile experiment.",
                      "priority": "%s",
                      "supportingEvidence": "Views: 18500 vs 12000",
                      "nextStep": "Run test %d in the next upload cycle"
                    }
                    """.formatted(i, i, i, i <= 2 ? "HIGH" : (i <= 4 ? "MEDIUM" : "LOW"), i));
        }
        sb.append(']');
        return sb.toString();
    }

    private String videoIdeasJson(int count) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                sb.append(',');
            }
            sb.append("""
                    {
                      "suggestedTitle": "Video Idea %d",
                      "concept": "Focused concept %d relevant to recent uploads.",
                      "suggestedHook": "Opening line %d for the viewer.",
                      "whyWorthTesting": "Worth testing to validate engagement lift.",
                      "observedSignal": "Inspired by sampled upload metrics."
                    }
                    """.formatted(i, i, i));
        }
        sb.append(']');
        return sb.toString();
    }
}
