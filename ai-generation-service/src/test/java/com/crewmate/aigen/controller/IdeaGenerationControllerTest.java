package com.crewmate.aigen.controller;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidIdeationRequestException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.dto.BrandBrainConfidence;
import com.crewmate.aigen.dto.GenerateIdeasRequest;
import com.crewmate.aigen.dto.GenerateIdeasResponse;
import com.crewmate.aigen.dto.GeneratedIdeaItem;
import com.crewmate.aigen.dto.IdeationContextSummary;
import com.crewmate.aigen.service.IdeaGenerationService;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdeaGenerationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IdeaGenerationService ideaGenerationService;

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
    void authenticatedRequestsForwardJwtIdentityAndBoundaryCountsAndSerializeResponseSafely() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String token = createToken(userId.toString());

        GenerateIdeasResponse oneIdeaResponse = sampleResponse(1, "Hindi");
        GenerateIdeasRequest minRequest = new GenerateIdeasRequest(
                1, "Hindi", "Focus on Spring Security", "Deep-Dive Video", accountId, true
        );
        when(ideaGenerationService.generateIdeas(eq(userId), eq(minRequest), eq(token)))
                .thenReturn(oneIdeaResponse);

        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ideaCount": 1,
                                  "language": "Hindi",
                                  "instructions": "Focus on Spring Security",
                                  "preferredFormat": "Deep-Dive Video",
                                  "accountId": "%s",
                                  "includeUnlisted": true,
                                  "userId": "%s"
                                }
                                """.formatted(accountId, UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ideaCount").value(1))
                .andExpect(jsonPath("$.language").value("Hindi"))
                .andExpect(jsonPath("$.ideas", hasSize(1)))
                .andExpect(jsonPath("$.ideas[0].title").value("JWT Audience & Issuer Pitfalls"))
                .andExpect(jsonPath("$.ideas[0].coreConcept").value("Hardening resource server claim checks."))
                .andExpect(jsonPath("$.ideas[0].contentCategory").value("Backend Security"))
                .andExpect(jsonPath("$.ideas[0].relatedBrandBrainAttributes[0]").value("Spring Security"))
                .andExpect(jsonPath("$.ideas[0].confidence").value("HIGH"))
                .andExpect(jsonPath("$.contextSummary.hasCreatorProfile").value(true))
                .andExpect(jsonPath("$.contextSummary.usedLiveYouTubeAccount").value(true))
                .andExpect(jsonPath("$.limitations[0]").value("Metadata-based ideation"))
                .andExpect(content().string(not(containsString(token))))
                .andExpect(content().string(not(containsString(jwtSecret))));

        // Upper boundary ideaCount = 10 and defaults ({} -> ideaCount=5, language=English)
        GenerateIdeasRequest maxRequest = new GenerateIdeasRequest(10, null, null, null, null, false);
        when(ideaGenerationService.generateIdeas(eq(userId), eq(maxRequest), eq(token)))
                .thenReturn(sampleResponse(10, "English"));
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ideaCount\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ideaCount").value(10))
                .andExpect(jsonPath("$.ideas", hasSize(10)));

        GenerateIdeasRequest defaultRequest = new GenerateIdeasRequest(null, null, null, null, null, null);
        when(ideaGenerationService.generateIdeas(eq(userId), eq(defaultRequest), eq(token)))
                .thenReturn(sampleResponse(5, "English"));
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ideaCount").value(5))
                .andExpect(jsonPath("$.language").value("English"));

        verify(ideaGenerationService, times(1)).generateIdeas(eq(userId), eq(minRequest), eq(token));
        verify(ideaGenerationService, times(1)).generateIdeas(eq(userId), eq(maxRequest), eq(token));
        verify(ideaGenerationService, times(1)).generateIdeas(eq(userId), eq(defaultRequest), eq(token));
        verifyNoMoreInteractions(ideaGenerationService);
    }

    @Test
    void rejectsUnauthenticatedInvalidSubjectAndInvalidPayloadsBeforeCallingService() throws Exception {
        String validToken = createToken(UUID.randomUUID().toString());
        String nonUuidSubToken = createToken("not-a-uuid");

        // Missing JWT -> 401
        mockMvc.perform(post("/api/generations/ideas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Invalid non-UUID JWT subject -> 401
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + nonUuidSubToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Invalid JSON -> 400
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Invalid ideaCount (0, -1, 11) -> 400
        for (int badCount : List.of(0, -1, 11)) {
            mockMvc.perform(post("/api/generations/ideas")
                            .header("Authorization", "Bearer " + validToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"ideaCount\":" + badCount + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.path").value("/api/generations/ideas"))
                    .andExpect(jsonPath("$.message").value(containsString("ideaCount")));
        }

        // includeUnlisted=true without accountId -> 400
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"includeUnlisted\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("includeUnlisted requires accountId")));

        // Oversized instructions (> 500) -> 400
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"instructions\":\"" + "x".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("instructions")));

        verifyNoInteractions(ideaGenerationService);
    }

    @Test
    void mapsIdeationValidationAndExistingServiceExceptionsWithoutLeakingSecrets() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId.toString());
        String body = "{\"ideaCount\":3}";

        // InvalidIdeationRequestException -> 400
        when(ideaGenerationService.generateIdeas(eq(userId), any(GenerateIdeasRequest.class), eq(token)))
                .thenThrow(new InvalidIdeationRequestException(
                        "Provide creator instructions or set up your Creator Profile, Brand Brain, or Idea Vault before generating ideas."));
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/generations/ideas"))
                .andExpect(jsonPath("$.message").value(containsString("Provide creator instructions")));

        // ResourceNotFoundException -> 404
        when(ideaGenerationService.generateIdeas(eq(userId), any(GenerateIdeasRequest.class), eq(token)))
                .thenThrow(new ResourceNotFoundException("Connected social account was not found"));
        mockMvc.perform(post("/api/generations/ideas")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // Preserved AiGenerationException statuses: 403, 409, 502, 503
        for (HttpStatus expected : List.of(
                HttpStatus.FORBIDDEN,
                HttpStatus.CONFLICT,
                HttpStatus.BAD_GATEWAY,
                HttpStatus.SERVICE_UNAVAILABLE
        )) {
            when(ideaGenerationService.generateIdeas(eq(userId), any(GenerateIdeasRequest.class), eq(token)))
                    .thenThrow(new AiGenerationException(expected, "Sanitized upstream status " + expected.value()));
            mockMvc.perform(post("/api/generations/ideas")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().is(expected.value()))
                    .andExpect(jsonPath("$.status").value(expected.value()))
                    .andExpect(jsonPath("$.message").value("Sanitized upstream status " + expected.value()))
                    .andExpect(content().string(not(containsString(token))));
        }
    }

    private GenerateIdeasResponse sampleResponse(int count, String language) {
        List<GeneratedIdeaItem> items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String suffix = i == 0 ? "" : " #" + (i + 1);
            items.add(new GeneratedIdeaItem(
                    "JWT Audience & Issuer Pitfalls" + suffix,
                    "Hardening resource server claim checks.",
                    "Walk through issuer mismatch and key rotation.",
                    "Backend Security",
                    "Authentication",
                    "Java developers",
                    "Why valid JWT signatures still fail in production",
                    "Deep-Dive Video",
                    "Grounded in active Spring Security attribute.",
                    List.of("Spring Security"),
                    BrandBrainConfidence.HIGH
            ));
        }
        return new GenerateIdeasResponse(
                count,
                language,
                items,
                new IdeationContextSummary(true, 1, 0, 2, 1, true, true),
                List.of("Metadata-based ideation")
        );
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
