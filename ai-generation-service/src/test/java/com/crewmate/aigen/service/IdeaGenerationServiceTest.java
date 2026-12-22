package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidIdeationRequestException;
import com.crewmate.aigen.dto.BrandBrainAttributeDto;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.BrandBrainConfidence;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.BrandBrainReviewStatus;
import com.crewmate.aigen.dto.BrandBrainSource;
import com.crewmate.aigen.dto.CreatorProfileContextDto;
import com.crewmate.aigen.dto.GenerateIdeasRequest;
import com.crewmate.aigen.dto.GenerateIdeasResponse;
import com.crewmate.aigen.dto.GeneratedIdeaCandidate;
import com.crewmate.aigen.dto.GeneratedIdeasPayload;
import com.crewmate.aigen.dto.IdeaVaultItemDto;
import com.crewmate.aigen.dto.PagedIdeaVaultDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto.AnalyzedVideoDto;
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
import java.util.Arrays;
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
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class IdeaGenerationServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-14T18:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate EXPECTED_END_DATE = LocalDate.of(2026, 12, 12);
    private static final LocalDate EXPECTED_START_DATE = LocalDate.of(2026, 11, 15);
    private static final ObjectMapper JSON_MAPPER = JsonMapper.builder().build();

    private UserBrandClient userBrandClient;
    private ContentIdeaClient contentIdeaClient;
    private SocialAnalyticsClient socialAnalyticsClient;
    private ChatModel chatModel;
    private IdeaGenerationService service;

    @BeforeEach
    void setUp() {
        userBrandClient = mock(UserBrandClient.class);
        contentIdeaClient = mock(ContentIdeaClient.class);
        socialAnalyticsClient = mock(SocialAnalyticsClient.class);
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());

        service = new IdeaGenerationService(
                userBrandClient,
                contentIdeaClient,
                socialAnalyticsClient,
                new IdeaPromptBuilder(),
                new IdeaGenerationValidator(),
                ChatClient.create(chatModel),
                FIXED_CLOCK
        );
    }

    @Test
    void generatesIdeasWithoutYouTubeUsingProfileBrandBrainHistoricalVideosAndIdeaVault(CapturedOutput logs)
            throws Exception {
        UUID userId = UUID.randomUUID();
        String jwt = "header.payload.creator-ideation-jwt";

        BrandBrainContextDto context = new BrandBrainContextDto(
                userId,
                sampleProfile(),
                true,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Engineering Channel",
                "a".repeat(64),
                "Covers Java & distributed systems",
                Instant.parse("2026-12-12T10:00:00Z"),
                List.of(
                        attr(BrandBrainAttributeType.PILLAR, "Backend Architecture", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.TONE_STYLE, "Code-First Practical", BrandBrainReviewStatus.EDITED)
                ),
                List.of(attr(BrandBrainAttributeType.CONTENT_GAP, "Crypto Hype", BrandBrainReviewStatus.REJECTED)),
                List.of("hist-1")
        );
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(context);
        when(userBrandClient.fetchBrandBrain(jwt)).thenReturn(new PersistedBrandBrainDto(
                true, context.brandBrainId(), userId, context.linkedSocialAccountId(), "Engineering Channel",
                "a".repeat(64), "Covers Java & distributed systems", Instant.parse("2026-12-12T10:00:00Z"),
                Instant.now(), Instant.now(), List.of(), context.activeAttributes(), context.excludedAttributes(),
                List.of(new AnalyzedVideoDto(
                        UUID.randomUUID(), "hist-1", "Old Spring Caching Video",
                        Instant.parse("2026-11-20T10:00:00Z"), "b".repeat(64), Instant.parse("2026-12-12T10:00:00Z")
                ))
        ));
        when(contentIdeaClient.fetchRecentIdeas(jwt)).thenReturn(new PagedIdeaVaultDto(
                List.of(new IdeaVaultItemDto(
                        UUID.randomUUID(), "Existing Vault Idea", "Saved notes", "Backend", "IDEA",
                        Instant.now(), Instant.now()
                )),
                0, 50, 1, 1, true
        ));

        GeneratedIdeasPayload payload = new GeneratedIdeasPayload(
                List.of(
                        candidate("Idempotency Keys in Spring Boot", "Handling duplicate webhook deliveries.",
                                List.of("Backend Architecture")),
                        candidate("PostgreSQL Lock Queues vs Outbox", "Comparing SKIP LOCKED trade-offs.",
                                List.of("Code-First Practical"))
                ),
                List.of("Based on creator profile and historical Brand Brain metadata.")
        );
        mockGeminiJsonResponse(payload);

        GenerateIdeasResponse response = service.generateIdeas(
                userId,
                new GenerateIdeasRequest(2, "English", "Focus on reliability", "Deep-Dive Video", null, false),
                jwt
        );

        assertThat(response.ideaCount()).isEqualTo(2);
        assertThat(response.language()).isEqualTo("English");
        assertThat(response.ideas()).hasSize(2);
        assertThat(response.ideas().getFirst().title()).isEqualTo("Idempotency Keys in Spring Boot");
        assertThat(response.contextSummary().hasCreatorProfile()).isTrue();
        assertThat(response.contextSummary().activeBrandBrainAttributesCount()).isEqualTo(2);
        assertThat(response.contextSummary().rejectedExclusionsCount()).isEqualTo(1);
        assertThat(response.contextSummary().recentVideosCount()).isEqualTo(1);
        assertThat(response.contextSummary().existingIdeasCount()).isEqualTo(1);
        assertThat(response.contextSummary().usedInstructions()).isTrue();
        assertThat(response.contextSummary().usedLiveYouTubeAccount()).isFalse();
        assertThat(response.limitations()).anyMatch(msg -> msg.contains("No live YouTube account"));

        // Never calls SocialAnalyticsClient when accountId is absent; never persists anything
        verifyNoInteractions(socialAnalyticsClient);
        verify(chatModel, times(1)).call(any(Prompt.class));
        verify(userBrandClient).fetchBrandBrainContext(jwt);
        verify(userBrandClient).fetchBrandBrain(jwt);
        verify(userBrandClient, never()).saveAnalyzedSnapshot(any(), any());
        verify(contentIdeaClient).fetchRecentIdeas(jwt);
        verifyNoMoreInteractions(contentIdeaClient);

        assertThat(logs.getOut() + logs.getErr())
                .doesNotContain(jwt)
                .doesNotContain("Idempotency Keys in Spring Boot")
                .doesNotContain("Focus on reliability");
    }

    @Test
    void generatesIdeasWithTwoPageOptionalYouTubeContextFilteringAndPreservingOrder() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.youtube-ideation-jwt";

        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, null));
        when(contentIdeaClient.fetchRecentIdeas(jwt)).thenReturn(new PagedIdeaVaultDto(List.of(), 0, 50, 0, 0, true));
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));

        // Page 1: stubs, private, unknown, duplicate, null, plus eligible public & unlisted (missing description allowed)
        List<YouTubeVideoAnalyticsItemDto> page1 = Arrays.asList(
                null,
                new YouTubeVideoAnalyticsItemDto("  ", "Blank ID", null, null, Instant.now(), 60L, "public", null),
                new YouTubeVideoAnalyticsItemDto("vid-stub", " ", "", null, null, null, null, null),
                videoWithPrivacy("vid-priv", "Private Video", "private"),
                videoWithPrivacy("vid-unknown", "Scheduled Video", "scheduled"),
                publicVideo("  vid-1 ", "Public One", null),
                videoWithPrivacy("vid-unlisted", "Unlisted Walkthrough", "unlisted"),
                publicVideo("vid-1", "Duplicate One", "Ignored")
        );
        // Page 2: 10 public videos + PAGE_3 token (must stop at MAX_PAGES = 2)
        List<YouTubeVideoAnalyticsItemDto> page2 = new ArrayList<>();
        for (int i = 2; i <= 11; i++) {
            page2.add(publicVideo("vid-" + i, "Public Video " + i, "Desc " + i));
        }

        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(page1, "PAGE_2_TOKEN", null, 30, EXPECTED_START_DATE, EXPECTED_END_DATE));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, "PAGE_2_TOKEN", 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(page2, "PAGE_3_IGNORED", "PREV", 30, EXPECTED_START_DATE, EXPECTED_END_DATE));

        mockGeminiJsonResponse(new GeneratedIdeasPayload(
                List.of(candidate("Distributed Tracing with Micrometer", "Trace correlation across services.", List.of())),
                List.of("Based on live YouTube metadata without Creator Profile or Brand Brain.")
        ));

        GenerateIdeasResponse response = service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", null, null, accountId, true),
                jwt
        );

        assertThat(response.ideaCount()).isEqualTo(1);
        assertThat(response.contextSummary().usedLiveYouTubeAccount()).isTrue();
        assertThat(response.contextSummary().recentVideosCount()).isEqualTo(12); // vid-1, vid-unlisted, vid-2..vid-11
        assertThat(response.contextSummary().hasCreatorProfile()).isFalse();
        assertThat(response.limitations())
                .anyMatch(msg -> msg.contains("Creator Profile"))
                .anyMatch(msg -> msg.contains("Brand Brain"))
                .anyMatch(msg -> msg.contains("Idea Vault is empty"));

        verify(socialAnalyticsClient, times(2))
                .fetchVideoAnalytics(eq(accountId), eq(EXPECTED_START_DATE), eq(EXPECTED_END_DATE), any(), eq(10), eq(jwt));

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(1)).call(promptCaptor.capture());
        String renderedPrompt = promptCaptor.getValue().getContents();
        assertThat(renderedPrompt)
                .contains("<fresh_published_content source=\"live_youtube_uploads\" count=\"12\">")
                .contains("videoId=vid-1")
                .contains("videoId=vid-unlisted")
                .doesNotContain("vid-priv")
                .doesNotContain("vid-stub")
                .doesNotContain("vid-unknown");
    }

    @Test
    void supportsInstructionsOnlyAndMissingBrandBrainProfileAndEmptyVaultWhileRejectingColdStart() throws Exception {
        UUID userId = UUID.randomUUID();
        String jwt = "header.payload.instructions-only-jwt";

        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, null));
        when(contentIdeaClient.fetchRecentIdeas(jwt)).thenReturn(new PagedIdeaVaultDto(List.of(), 0, 50, 0, 0, true));

        // Instructions only -> allowed and succeeds
        mockGeminiJsonResponse(new GeneratedIdeasPayload(
                List.of(candidate("Lighting Setup Under 50 Dollars", "Practical budget lighting guide.", List.of())),
                List.of("Generated from creator instructions only.")
        ));
        GenerateIdeasResponse instructionsResponse = service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", "Budget indie filmmaking tips", null, null, false),
                jwt
        );
        assertThat(instructionsResponse.ideaCount()).isEqualTo(1);
        assertThat(instructionsResponse.contextSummary().usedInstructions()).isTrue();
        assertThat(instructionsResponse.contextSummary().usedLiveYouTubeAccount()).isFalse();
        verify(userBrandClient, never()).fetchBrandBrain(any());
        verifyNoInteractions(socialAnalyticsClient);

        // Cold-start (no profile, no Brand Brain, no vault ideas, no YouTube, no instructions) -> 400 InvalidIdeationRequestException
        assertThatThrownBy(() -> service.generateIdeas(
                userId,
                new GenerateIdeasRequest(3, "English", "   ", null, null, false),
                jwt
        )).isInstanceOf(InvalidIdeationRequestException.class);
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    void rejectsInvalidIdentityInvalidYouTubeAccountStatesAndAbortsOnPageTwoFailure(CapturedOutput logs) {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.security-ideation-jwt";

        // Auth guards
        assertThatThrownBy(() -> service.generateIdeas(null, new GenerateIdeasRequest(1, null, "hi", null, null, false), jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> service.generateIdeas(userId, new GenerateIdeasRequest(1, null, "hi", null, null, false), "  "))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> service.generateIdeas(userId, new GenerateIdeasRequest(1, null, "hi", null, null, true), jwt))
                .isInstanceOf(InvalidIdeationRequestException.class);

        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, sampleProfile()));
        when(contentIdeaClient.fetchRecentIdeas(jwt)).thenReturn(new PagedIdeaVaultDto(List.of(), 0, 50, 0, 0, true));

        // Non-YouTube platform -> 400 InvalidIdeationRequestException
        doReturn(new SocialAccountDto(
                accountId, "INSTAGRAM", "ig-1", "IG", null, "ACTIVE",
                List.of(IdeaGenerationService.YOUTUBE_READONLY_SCOPE, IdeaGenerationService.YOUTUBE_ANALYTICS_SCOPE),
                null, null, null
        )).when(socialAnalyticsClient).fetchAccount(accountId, jwt);
        assertThatThrownBy(() -> service.generateIdeas(
                userId, new GenerateIdeasRequest(1, null, null, null, accountId, false), jwt
        )).isInstanceOf(InvalidIdeationRequestException.class);

        // Inactive account statuses -> 409 CONFLICT
        for (String status : List.of("NEEDS_REAUTH", "REVOKED", "DISCONNECTED")) {
            doReturn(new SocialAccountDto(
                    accountId, "YOUTUBE", "UC_1", "Channel", null, status,
                    List.of(IdeaGenerationService.YOUTUBE_READONLY_SCOPE, IdeaGenerationService.YOUTUBE_ANALYTICS_SCOPE),
                    null, null, null
            )).when(socialAnalyticsClient).fetchAccount(accountId, jwt);
            assertThatThrownBy(() -> service.generateIdeas(
                    userId, new GenerateIdeasRequest(1, null, null, null, accountId, false), jwt
            )).isInstanceOf(AiGenerationException.class)
                    .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        }

        // Missing required OAuth scope -> 403 FORBIDDEN
        doReturn(new SocialAccountDto(
                accountId, "YOUTUBE", "UC_1", "Channel", null, "ACTIVE",
                List.of(IdeaGenerationService.YOUTUBE_READONLY_SCOPE),
                null, null, null
        )).when(socialAnalyticsClient).fetchAccount(accountId, jwt);
        assertThatThrownBy(() -> service.generateIdeas(
                userId, new GenerateIdeasRequest(1, null, null, null, accountId, false), jwt
        )).isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        // Page 2 failure aborts cleanly without invoking Gemini
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));
        doReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(publicVideo("vid-1", "One", null)), "PAGE_2", null, 20, EXPECTED_START_DATE, EXPECTED_END_DATE
        )).when(socialAnalyticsClient).fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        );
        doThrow(new AiGenerationException(HttpStatus.BAD_GATEWAY, "Page 2 upstream error"))
                .when(socialAnalyticsClient).fetchVideoAnalytics(
                        accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, "PAGE_2", 10, jwt
                );
        assertThatThrownBy(() -> service.generateIdeas(
                userId, new GenerateIdeasRequest(1, null, null, null, accountId, false), jwt
        )).isInstanceOf(AiGenerationException.class);

        verifyNoInteractions(chatModel);
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(jwt);
    }

    @Test
    void sanitizesGeminiFailuresRejectsNullOrInvalidPayloadsAndEnforcesSingleCall(CapturedOutput logs)
            throws Exception {
        UUID userId = UUID.randomUUID();
        String jwt = "header.payload.gemini-failure-jwt";

        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, sampleProfile()));
        when(contentIdeaClient.fetchRecentIdeas(jwt)).thenReturn(new PagedIdeaVaultDto(
                List.of(new IdeaVaultItemDto(
                        UUID.randomUUID(), "Already Saved Idea", null, "Backend", "IDEA", Instant.now(), Instant.now()
                )),
                0, 50, 1, 1, true
        ));

        // Gemini runtime exception -> sanitized 502 without leaking provider details or JWT
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("gemini-api-key-leak"));
        assertThatThrownBy(() -> service.generateIdeas(
                userId, new GenerateIdeasRequest(1, "English", null, null, null, false), jwt
        ))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY))
                .hasMessageNotContaining("gemini-api-key-leak")
                .hasMessageNotContaining(jwt);

        // Null structured response -> rejected by validator
        doReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("null")))))
                .when(chatModel).call(any(Prompt.class));
        assertThatThrownBy(() -> service.generateIdeas(
                userId, new GenerateIdeasRequest(1, "English", null, null, null, false), jwt
        )).isInstanceOf(AiGenerationException.class);

        // Invalid payload colliding with Idea Vault -> rejected by IdeaGenerationValidator
        String collidingJson = JSON_MAPPER.writeValueAsString(new GeneratedIdeasPayload(
                List.of(candidate("Already Saved Idea", "Duplicate concept", List.of())),
                List.of("Metadata only")
        ));
        doReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(collidingJson)))))
                .when(chatModel).call(any(Prompt.class));
        assertThatThrownBy(() -> service.generateIdeas(
                userId, new GenerateIdeasRequest(1, "English", null, null, null, false), jwt
        ))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to generate valid content ideas. Please try again later.")
                .hasMessageNotContaining("Already Saved Idea");

        verify(chatModel, times(3)).call(any(Prompt.class)); // 1 call per generateIdeas invocation, no retries
        verify(userBrandClient, never()).saveAnalyzedSnapshot(any(), any());
        assertThat(logs.getOut() + logs.getErr())
                .doesNotContain("gemini-api-key-leak")
                .doesNotContain(jwt)
                .doesNotContain("Already Saved Idea");
    }

    @Test
    void excludesUnlistedOnSinglePageYouTubeAndHandlesEmptyProfileAndPartialContexts() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.refinement-regression-jwt";

        // 1. Single-page YouTube response (nextPageToken == null) with includeUnlisted = false excludes unlisted
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, null));
        when(contentIdeaClient.fetchRecentIdeas(jwt)).thenReturn(new PagedIdeaVaultDto(List.of(), 0, 50, 0, 0, true));
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(activeYouTubeAccount(accountId));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, EXPECTED_START_DATE, EXPECTED_END_DATE, null, 10, jwt
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(
                        publicVideo("vid-pub", "Public Tutorial", "Desc"),
                        videoWithPrivacy("vid-unlisted", "Secret Unlisted", "unlisted")
                ),
                null,
                null,
                2,
                EXPECTED_START_DATE,
                EXPECTED_END_DATE
        ));
        mockGeminiJsonResponse(new GeneratedIdeasPayload(
                List.of(candidate("Single Page Public Idea", "Grounded in single page public video.", List.of())),
                List.of("Metadata-only context")
        ));

        GenerateIdeasResponse singlePageResponse = service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", null, null, accountId, false),
                jwt
        );
        assertThat(singlePageResponse.contextSummary().recentVideosCount()).isEqualTo(1);
        verify(socialAnalyticsClient, times(1))
                .fetchVideoAnalytics(eq(accountId), eq(EXPECTED_START_DATE), eq(EXPECTED_END_DATE), isNull(), eq(10), eq(jwt));
        ArgumentCaptor<Prompt> singlePagePrompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(1)).call(singlePagePrompt.capture());
        assertThat(singlePagePrompt.getValue().getContents())
                .contains("Public Tutorial")
                .doesNotContain("Secret Unlisted");

        // 2. Empty CreatorProfileDTO alone is rejected by cold-start guard; with instructions reports hasCreatorProfile=false
        CreatorProfileContextDto emptyProfile = new CreatorProfileContextDto(
                null, "  ", "", "\t", List.of("   "), null, null, null
        );
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, emptyProfile));
        assertThatThrownBy(() -> service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", null, null, null, false),
                jwt
        )).isInstanceOf(InvalidIdeationRequestException.class);

        mockGeminiJsonResponse(new GeneratedIdeasPayload(
                List.of(candidate("Instructions With Empty Profile", "Concept", List.of())),
                List.of("Based on instructions")
        ));
        GenerateIdeasResponse emptyProfileWithInstructions = service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", "Teach API testing", null, null, false),
                jwt
        );
        assertThat(emptyProfileWithInstructions.contextSummary().hasCreatorProfile()).isFalse();
        assertThat(emptyProfileWithInstructions.limitations())
                .anyMatch(msg -> msg.contains("Creator Profile is not yet configured"));

        // 3. Active attributes alongside missing Creator Profile -> succeeds
        BrandBrainContextDto activeWithoutProfile = new BrandBrainContextDto(
                userId,
                null,
                true,
                UUID.randomUUID(),
                null,
                null,
                null,
                null,
                null,
                List.of(attr(BrandBrainAttributeType.PILLAR, "Backend Testing", BrandBrainReviewStatus.ACCEPTED)),
                List.of(),
                List.of()
        );
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(activeWithoutProfile);
        mockGeminiJsonResponse(new GeneratedIdeasPayload(
                List.of(candidate("Contract Testing with MockMvc", "Focused backend test strategy.", List.of("Backend Testing"))),
                List.of("No Creator Profile")
        ));
        GenerateIdeasResponse activeOnlyResponse = service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", null, null, null, false),
                jwt
        );
        assertThat(activeOnlyResponse.contextSummary().hasCreatorProfile()).isFalse();
        assertThat(activeOnlyResponse.contextSummary().activeBrandBrainAttributesCount()).isEqualTo(1);
        assertThat(activeOnlyResponse.ideas().getFirst().relatedBrandBrainAttributes())
                .containsExactly("Backend Testing");

        // 4. Existing Creator Profile without Brand Brain -> succeeds
        when(userBrandClient.fetchBrandBrainContext(jwt)).thenReturn(emptyContext(userId, sampleProfile()));
        mockGeminiJsonResponse(new GeneratedIdeasPayload(
                List.of(candidate("Spring Boot Profiling Tips", "Profile-grounded idea without Brand Brain.", List.of())),
                List.of("No Brand Brain")
        ));
        GenerateIdeasResponse profileWithoutBrandBrain = service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", null, null, null, false),
                jwt
        );
        assertThat(profileWithoutBrandBrain.contextSummary().hasCreatorProfile()).isTrue();
        assertThat(profileWithoutBrandBrain.contextSummary().activeBrandBrainAttributesCount()).isZero();
        assertThat(profileWithoutBrandBrain.limitations())
                .anyMatch(msg -> msg.contains("No Brand Brain analysis or attributes exist yet"));

        // 5. Defensive null SocialAccountDto maps cleanly to sanitized 502 AiGenerationException
        when(socialAnalyticsClient.fetchAccount(accountId, jwt)).thenReturn(null);
        assertThatThrownBy(() -> service.generateIdeas(
                userId,
                new GenerateIdeasRequest(1, "English", null, null, accountId, false),
                jwt
        ))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    private void mockGeminiJsonResponse(GeneratedIdeasPayload payload) throws Exception {
        String json = JSON_MAPPER.writeValueAsString(payload);
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
    }

    private GeneratedIdeaCandidate candidate(String title, String coreConcept, List<String> relatedAttrs) {
        return new GeneratedIdeaCandidate(
                title,
                coreConcept,
                "Actionable creator outline grounded in context.",
                "Backend Engineering",
                "Architecture",
                "Backend engineers",
                "Why production bugs happen here",
                "Deep-Dive Video",
                "Matches creator context and avoids duplicates.",
                relatedAttrs,
                BrandBrainConfidence.HIGH
        );
    }

    private CreatorProfileContextDto sampleProfile() {
        return new CreatorProfileContextDto(
                "Backend engineer creating technical explainers",
                "Software Engineering",
                "English",
                "Java backend engineers",
                List.of("Spring Boot", "Distributed Systems"),
                "Clear and practical",
                "Show real patterns",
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
                "UC_TEST",
                "Test Channel",
                "https://www.youtube.com/channel/UC_TEST",
                "ACTIVE",
                List.of(
                        IdeaGenerationService.YOUTUBE_READONLY_SCOPE,
                        IdeaGenerationService.YOUTUBE_ANALYTICS_SCOPE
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

    private BrandBrainAttributeDto attr(
            BrandBrainAttributeType type,
            String label,
            BrandBrainReviewStatus status
    ) {
        return new BrandBrainAttributeDto(
                UUID.randomUUID(),
                type,
                label,
                "Description",
                BrandBrainConfidence.HIGH,
                type == BrandBrainAttributeType.AUDIENCE_HYPOTHESIS,
                "Evidence",
                BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS,
                status,
                "a".repeat(64),
                Instant.now(),
                Instant.now()
        );
    }
}
