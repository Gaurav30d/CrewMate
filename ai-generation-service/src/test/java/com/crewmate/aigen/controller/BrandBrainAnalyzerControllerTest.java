package com.crewmate.aigen.controller;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidBrandBrainAnalysisRequestException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.dto.AnalyzeBrandBrainRequest;
import com.crewmate.aigen.dto.AnalyzeBrandBrainResponse;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.BrandBrainConfidence;
import com.crewmate.aigen.dto.BrandBrainFindingDto;
import com.crewmate.aigen.dto.BrandBrainReviewStatus;
import com.crewmate.aigen.dto.BrandBrainSource;
import com.crewmate.aigen.service.BrandBrainAnalyzerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BrandBrainAnalyzerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BrandBrainAnalyzerService brandBrainAnalyzerService;

    @MockitoBean
    private ChatModel chatModel;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder jwtEncoder;

    @BeforeEach
    void setUp() {
        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        jwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void authenticatedRequestForwardsUserIdAndBearerTokenAndReturnsResponse() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID brandBrainId = UUID.randomUUID();
        UUID findingId = UUID.randomUUID();
        String token = createToken(userId.toString());
        Instant analyzedAt = Instant.parse("2026-12-15T12:00:00Z");

        AnalyzeBrandBrainResponse serviceResponse = new AnalyzeBrandBrainResponse(
                true,
                brandBrainId,
                accountId,
                "UCNUgKxna_dfRFRh4E0nse_Q",
                "Just Being Gaurav",
                12,
                3,
                "Covers Java engineering, campus vlogs, and career preparation.",
                "a".repeat(64),
                analyzedAt,
                Map.of(
                        BrandBrainAttributeType.PILLAR,
                        List.of(new BrandBrainFindingDto(
                                findingId,
                                BrandBrainAttributeType.PILLAR,
                                "Java & Spring Boot",
                                "Backend development tutorials",
                                BrandBrainConfidence.HIGH,
                                false,
                                "Observed in 4 recent uploads",
                                BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS,
                                BrandBrainReviewStatus.PENDING_REVIEW
                        ))
                ),
                List.of("Metadata-only analysis")
        );

        when(brandBrainAnalyzerService.analyze(
                eq(userId),
                eq(new AnalyzeBrandBrainRequest(accountId, 15, true, false)),
                eq(token)
        )).thenReturn(serviceResponse);

        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": "%s",
                                  "maxVideos": 15,
                                  "includeUnlisted": true,
                                  "forceRefresh": false
                                }
                                """.formatted(accountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysisPerformed").value(true))
                .andExpect(jsonPath("$.brandBrainId").value(brandBrainId.toString()))
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.channelId").value("UCNUgKxna_dfRFRh4E0nse_Q"))
                .andExpect(jsonPath("$.channelName").value("Just Being Gaurav"))
                .andExpect(jsonPath("$.videosAnalyzedCount").value(12))
                .andExpect(jsonPath("$.attributesGeneratedCount").value(3))
                .andExpect(jsonPath("$.sourceFingerprint").value("a".repeat(64)))
                .andExpect(jsonPath("$.findingsByType.PILLAR[0].id").value(findingId.toString()))
                .andExpect(jsonPath("$.findingsByType.PILLAR[0].reviewStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.limitations[0]").value("Metadata-only analysis"))
                .andExpect(content().string(not(containsString(token))));

        verify(brandBrainAnalyzerService).analyze(
                eq(userId),
                eq(new AnalyzeBrandBrainRequest(accountId, 15, true, false)),
                eq(token)
        );
    }

    @Test
    void rejectsUnauthenticatedAndInvalidRequestsBeforeCallingService() throws Exception {
        UUID accountId = UUID.randomUUID();
        String token = createToken(UUID.randomUUID().toString());

        // Unauthenticated -> 401
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + accountId + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Missing accountId -> 400
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxVideos\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/generations/brand-brain/analyze"))
                .andExpect(jsonPath("$.message").value(containsString("accountId")));

        // maxVideos below minimum (0) -> 400
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + accountId + "\",\"maxVideos\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("maxVideos")));

        // maxVideos above maximum (21) -> 400
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + accountId + "\",\"maxVideos\":21}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("maxVideos")));

        // Malformed JSON -> 400
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(brandBrainAnalyzerService);
    }

    @Test
    void mapsDomainAndExistingServiceExceptionsSafely() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String token = createToken(userId.toString());
        String body = "{\"accountId\":\"" + accountId + "\"}";

        // InvalidBrandBrainAnalysisRequestException -> 400
        when(brandBrainAnalyzerService.analyze(eq(userId), any(AnalyzeBrandBrainRequest.class), eq(token)))
                .thenThrow(new InvalidBrandBrainAnalysisRequestException(
                        "No eligible published YouTube videos were found to analyze"));
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("No eligible published YouTube videos were found to analyze"))
                .andExpect(jsonPath("$.path").value("/api/generations/brand-brain/analyze"));

        // ResourceNotFoundException -> 404
        when(brandBrainAnalyzerService.analyze(eq(userId), any(AnalyzeBrandBrainRequest.class), eq(token)))
                .thenThrow(new ResourceNotFoundException("Connected social account was not found"));
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // 403 Forbidden preserved
        when(brandBrainAnalyzerService.analyze(eq(userId), any(AnalyzeBrandBrainRequest.class), eq(token)))
                .thenThrow(new AiGenerationException(
                        HttpStatus.FORBIDDEN, "Connected YouTube account does not have the required YouTube permissions"));
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // 409 Conflict preserved
        when(brandBrainAnalyzerService.analyze(eq(userId), any(AnalyzeBrandBrainRequest.class), eq(token)))
                .thenThrow(new AiGenerationException(
                        HttpStatus.CONFLICT, "Connected YouTube account is not active. Please reconnect your account."));
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // 503 Service Unavailable preserved
        when(brandBrainAnalyzerService.analyze(eq(userId), any(AnalyzeBrandBrainRequest.class), eq(token)))
                .thenThrow(new AiGenerationException(
                        HttpStatus.SERVICE_UNAVAILABLE, "YouTube analytics service is temporarily unavailable. Please try again later."));
        mockMvc.perform(post("/api/generations/brand-brain/analyze")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    private String createToken(String subject) {
        Instant now = Instant.now();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtIssuer)
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
