package com.crewmate.aigen.controller;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.dto.MonthlyChannelAnalyticsComparisonDto;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;
import com.crewmate.aigen.dto.YouTubeChannelAnalyticsDto;
import com.crewmate.aigen.dto.YouTubeMetricSummaryDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import com.crewmate.aigen.security.JwtSubjectExtractor;
import com.crewmate.aigen.service.MonthlyComparisonDateResolver;
import com.crewmate.aigen.service.SocialAnalyticsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PerformanceCoachControllerTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-14T18:00:00Z"), ZoneOffset.UTC);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SocialAnalyticsClient socialAnalyticsClient;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private Clock clock;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(clock.instant()).thenReturn(FIXED_CLOCK.instant());
        when(clock.getZone()).thenReturn(FIXED_CLOCK.getZone());
        when(clock.withZone(any(ZoneId.class))).thenAnswer(inv -> FIXED_CLOCK.withZone(inv.getArgument(0)));

        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void analyzesCurrentMonthWhenMonthOmittedAndSerializesFullCoachReport() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String token = createToken(userId.toString(), jwtIssuer, Instant.now().plusSeconds(900));
        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_CLOCK);

        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, token))
                .thenReturn(sampleComparison(accountId, window));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, window.currentStartDate(), window.currentEndDate(), 10, token
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(new YouTubeVideoAnalyticsItemDto(
                        "vid_1",
                        "Spring Boot JWT Tips",
                        "Quick walkthrough",
                        "https://img/vid1.jpg",
                        Instant.parse("2026-12-03T10:00:00Z"),
                        40L,
                        "public",
                        new YouTubeMetricSummaryDto(3200, 2100, 39, 180, 14, 7, 24, 1)
                )),
                null,
                null,
                1,
                window.currentStartDate(),
                window.currentEndDate()
        ));
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(validCoachJson("IMPROVED"))))));

        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.channelName").value("Just Being Gaurav"))
                .andExpect(jsonPath("$.selectedMonth").value("2026-12"))
                .andExpect(jsonPath("$.currentPeriod.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.currentPeriod.endDate").value("2026-12-12"))
                .andExpect(jsonPath("$.previousPeriod.startDate").value("2026-11-01"))
                .andExpect(jsonPath("$.previousPeriod.endDate").value("2026-11-12"))
                .andExpect(jsonPath("$.performanceAssessment.trend").value("IMPROVED"))
                .andExpect(jsonPath("$.strengths", hasSize(1)))
                .andExpect(jsonPath("$.improvementOpportunities", hasSize(1)))
                .andExpect(jsonPath("$.recommendations", hasSize(5)))
                .andExpect(jsonPath("$.nextVideoIdeas", hasSize(3)))
                .andExpect(jsonPath("$.analysisLimitations", hasSize(1)));

        verify(socialAnalyticsClient).fetchChannelAnalyticsComparison(accountId, window, token);
        verify(socialAnalyticsClient).fetchVideoAnalytics(
                accountId, window.currentStartDate(), window.currentEndDate(), 10, token
        );
        verify(chatModel).call(any(Prompt.class));
    }

    @Test
    void analyzesSelectedCompleteMonthWhenProvided() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String token = createToken(userId.toString(), jwtIssuer, Instant.now().plusSeconds(900));
        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveForMonth(FIXED_CLOCK, YearMonth.of(2026, 10));

        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, token))
                .thenReturn(flatComparison(accountId, window));
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, window.currentStartDate(), window.currentEndDate(), 10, token
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, window.currentStartDate(), window.currentEndDate()
        ));
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(validCoachJson("STABLE"))))));

        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "month": "2026-10"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selectedMonth").value("2026-10"))
                .andExpect(jsonPath("$.currentPeriod.startDate").value("2026-10-01"))
                .andExpect(jsonPath("$.currentPeriod.endDate").value("2026-10-31"))
                .andExpect(jsonPath("$.previousPeriod.startDate").value("2026-09-01"))
                .andExpect(jsonPath("$.previousPeriod.endDate").value("2026-09-30"))
                .andExpect(jsonPath("$.performanceAssessment.trend").value("STABLE"));
    }

    @Test
    void rejectsMissingAccountIdInvalidMonthFormatAndUnavailableFutureMonth() throws Exception {
        String token = createToken(UUID.randomUUID().toString(), jwtIssuer, Instant.now().plusSeconds(900));
        UUID accountId = UUID.randomUUID();

        // Missing accountId -> 400
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "month": "2026-10"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("accountId")));

        // Blank month "" -> 400 (never silently defaults to current month)
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "month": ""
                                }
                                """.formatted(accountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or invalid request body"));

        // Whitespace month "   " -> 400
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "month": "   "
                                }
                                """.formatted(accountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or invalid request body"));

        // Single-digit month "2026-1" -> 400
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "month": "2026-1"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or invalid request body"));

        // Out-of-range month "2026-13" -> 400
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "month": "2026-13"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or invalid request body"));

        // Numeric month -> 400
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "month": 202612
                                }
                                """.formatted(accountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or invalid request body"));

        // Future / unavailable month -> 400
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "month": "2027-01"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("2027-01")));

        verifyNoInteractions(socialAnalyticsClient, chatModel);
    }

    @Test
    void enforcesAuthenticationAndValidUserSubjectContext() throws Exception {
        UUID accountId = UUID.randomUUID();
        String validBody = """
                {
                  "accountId": "%s"
                }
                """.formatted(accountId);

        // Missing Authorization header -> 401
        mockMvc.perform(post("/api/generations/performance-coach")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Invalid JWT -> 401
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer not-a-valid-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Signed JWT without sub claim -> 401
        String missingSubToken = createToken(null, jwtIssuer, Instant.now().plusSeconds(900));
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + missingSubToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Signed JWT with non-UUID sub claim -> 401
        String nonUuidSubToken = createToken("not-a-uuid", jwtIssuer, Instant.now().plusSeconds(900));
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + nonUuidSubToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Blank JWT token value rejected by JwtSubjectExtractor
        Jwt blankValueJwt = org.mockito.Mockito.mock(Jwt.class);
        when(blankValueJwt.getTokenValue()).thenReturn("   ");
        assertThatThrownBy(() -> JwtSubjectExtractor.extractBearerToken(blankValueJwt))
                .isInstanceOf(InsufficientAuthenticationException.class);

        verifyNoInteractions(socialAnalyticsClient, chatModel);
    }

    @Test
    void preservesUpstreamErrorsAndSanitizesGeminiFailures() throws Exception {
        String token = createToken(UUID.randomUUID().toString(), jwtIssuer, Instant.now().plusSeconds(900));
        UUID accountId = UUID.randomUUID();
        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveCurrentMonth(FIXED_CLOCK);

        when(socialAnalyticsClient.fetchChannelAnalyticsComparison(accountId, window, token))
                .thenThrow(new ResourceNotFoundException("Connected social account was not found"));
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        org.mockito.Mockito.doThrow(new AiGenerationException(
                        HttpStatus.CONFLICT,
                        "Connected YouTube account is disconnected or requires reauthorization"
                ))
                .when(socialAnalyticsClient)
                .fetchChannelAnalyticsComparison(accountId, window, token);
        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // Analytics succeeds, Gemini fails with secret in exception message -> sanitized 502
        org.mockito.Mockito.doReturn(sampleComparison(accountId, window))
                .when(socialAnalyticsClient)
                .fetchChannelAnalyticsComparison(accountId, window, token);
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, window.currentStartDate(), window.currentEndDate(), 10, token
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, window.currentStartDate(), window.currentEndDate()
        ));
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Gemini upstream error AIzaSecretCoachKey"));

        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s"
                                }
                                """.formatted(accountId)))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("Failed to generate performance coaching report. Please try again later."))
                .andExpect(jsonPath("$.message").value(not(containsString("AIzaSecretCoachKey"))))
                .andExpect(jsonPath("$.message").value(not(containsString(token))));
        // Client-submitted fake analytics fields are ignored; only retrieved upstream analytics reach Gemini
        org.mockito.Mockito.doReturn(sampleComparison(accountId, window))
                .when(socialAnalyticsClient)
                .fetchChannelAnalyticsComparison(accountId, window, token);
        when(socialAnalyticsClient.fetchVideoAnalytics(
                accountId, window.currentStartDate(), window.currentEndDate(), 10, token
        )).thenReturn(new YouTubeVideoAnalyticsPageDto(
                List.of(), null, null, 0, window.currentStartDate(), window.currentEndDate()
        ));
        org.mockito.Mockito.reset(chatModel);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(validCoachJson("IMPROVED"))))));

        mockMvc.perform(post("/api/generations/performance-coach")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "views": 999999,
                                  "estimatedMinutesWatched": 888888
                                }
                                """.formatted(accountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.performanceAssessment.trend").value("IMPROVED"));

        org.mockito.ArgumentCaptor<Prompt> promptCaptor = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        org.assertj.core.api.Assertions.assertThat(promptCaptor.getValue().getContents())
                .contains("views=18500")
                .doesNotContain("999999")
                .doesNotContain("888888");
    }

    private MonthlyChannelAnalyticsComparisonDto flatComparison(
            UUID accountId,
            MonthlyComparisonWindow window
    ) {
        return new MonthlyChannelAnalyticsComparisonDto(
                window,
                new YouTubeChannelAnalyticsDto(
                        accountId,
                        "UC_GAURAV",
                        "Just Being Gaurav",
                        window.currentStartDate(),
                        window.currentEndDate(),
                        new YouTubeMetricSummaryDto(12050, 19450, 92, 825, 55, 21, 110, 9),
                        List.of()
                ),
                new YouTubeChannelAnalyticsDto(
                        accountId,
                        "UC_GAURAV",
                        "Just Being Gaurav",
                        window.previousStartDate(),
                        window.previousEndDate(),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9),
                        List.of()
                )
        );
    }

    private MonthlyChannelAnalyticsComparisonDto sampleComparison(
            UUID accountId,
            MonthlyComparisonWindow window
    ) {
        return new MonthlyChannelAnalyticsComparisonDto(
                window,
                new YouTubeChannelAnalyticsDto(
                        accountId,
                        "UC_GAURAV",
                        "Just Being Gaurav",
                        window.currentStartDate(),
                        window.currentEndDate(),
                        new YouTubeMetricSummaryDto(18500, 29400, 95, 1240, 88, 42, 170, 3),
                        List.of()
                ),
                new YouTubeChannelAnalyticsDto(
                        accountId,
                        "UC_GAURAV",
                        "Just Being Gaurav",
                        window.previousStartDate(),
                        window.previousEndDate(),
                        new YouTubeMetricSummaryDto(12000, 19500, 92, 820, 55, 21, 110, 9),
                        List.of()
                )
        );
    }

    private String validCoachJson(String trend) {
        return """
                {
                  "performanceAssessment": {
                    "trend": "%s",
                    "summary": "Views reached 18500 compared with 12000 in the prior window.",
                    "keyEvidence": ["Views: 18500 vs 12000 previously"]
                  },
                  "strengths": [
                    {
                      "title": "Higher view volume",
                      "explanation": "Total views increased over the comparison window.",
                      "supportingEvidence": "18500 views vs 12000 views previously."
                    }
                  ],
                  "improvementOpportunities": [
                    {
                      "title": "Test viewer discussion prompts",
                      "explanation": "Testing direct comment questions could increase viewer replies.",
                      "supportingEvidence": "88 comments on 18500 views.",
                      "practicalAction": "End the next upload with a focused question."
                    }
                  ],
                  "recommendations": [
                    {
                      "title": "Rec 1",
                      "description": "Desc 1",
                      "reason": "May indicate higher watch interest.",
                      "priority": "HIGH",
                      "supportingEvidence": "18500 views",
                      "nextStep": "Test hook variation"
                    },
                    {
                      "title": "Rec 2",
                      "description": "Desc 2",
                      "reason": "Could suggest retention room.",
                      "priority": "HIGH",
                      "supportingEvidence": "95s AVD",
                      "nextStep": "Tighten intro"
                    },
                    {
                      "title": "Rec 3",
                      "description": "Desc 3",
                      "reason": "Worth testing engagement prompt.",
                      "priority": "MEDIUM",
                      "supportingEvidence": "88 comments",
                      "nextStep": "Pin discussion question"
                    },
                    {
                      "title": "Rec 4",
                      "description": "Desc 4",
                      "reason": "Observed share activity.",
                      "priority": "MEDIUM",
                      "supportingEvidence": "42 shares",
                      "nextStep": "Include shareable checklist"
                    },
                    {
                      "title": "Rec 5",
                      "description": "Desc 5",
                      "reason": "Track baseline retention.",
                      "priority": "LOW",
                      "supportingEvidence": "170 subscribersGained",
                      "nextStep": "Monitor next month"
                    }
                  ],
                  "nextVideoIdeas": [
                    {
                      "suggestedTitle": "Idea 1",
                      "concept": "Concept 1",
                      "suggestedHook": "Hook 1",
                      "whyWorthTesting": "Worth testing based on recent upload signal.",
                      "observedSignal": "3200 views on sampled upload."
                    },
                    {
                      "suggestedTitle": "Idea 2",
                      "concept": "Concept 2",
                      "suggestedHook": "Hook 2",
                      "whyWorthTesting": "Worth testing watch duration carryover.",
                      "observedSignal": "95s channel average view duration."
                    },
                    {
                      "suggestedTitle": "Idea 3",
                      "concept": "Concept 3",
                      "suggestedHook": "Hook 3",
                      "whyWorthTesting": "Worth testing deeper walkthrough.",
                      "observedSignal": "24 subscribers gained on sampled video."
                    }
                  ],
                  "analysisLimitations": [
                    "Sampled video list contains up to 10 recent playlist uploads and is not ranked globally."
                  ]
                }
                """.formatted(trend);
    }

    private String createToken(String subject, String issuer, Instant expiresAt) {
        Instant issuedAt = expiresAt.minusSeconds(900);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("email", "creator@example.com");
        if (subject != null) {
            claims.subject(subject);
        }
        return testJwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }
}
