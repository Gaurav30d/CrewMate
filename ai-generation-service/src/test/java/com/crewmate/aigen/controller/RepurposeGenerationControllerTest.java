package com.crewmate.aigen.controller;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.dto.LibrarySourceItemDto;
import com.crewmate.aigen.service.ContentLibraryClient;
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
import java.util.UUID;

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
class RepurposeGenerationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ContentLibraryClient contentLibraryClient;

    @MockitoBean
    private ChatModel chatModel;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void repurposeWithValidLibraryItemForwardsJwtAndReturnsOkWithDefaultLanguage() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        when(contentLibraryClient.fetchLibraryItem(itemId, token)).thenReturn(new LibrarySourceItemDto(
                itemId,
                userId,
                "JWT Validation Mistakes",
                "SCRIPT",
                "Always check signature, expiration, and issuer claims.",
                Instant.now(),
                Instant.now()
        ));

        String providerJson = """
                {
                  "outputs": [
                    {
                      "platform": "YOUTUBE_SHORT",
                      "title": "Stop Skipping JWT Issuer Checks",
                      "hook": "Checking the JWT signature isn't enough.",
                      "sections": [
                        {
                          "label": "Opening",
                          "spokenText": "Checking the JWT signature isn't enough.",
                          "visualSuggestion": "Code snippet highlighting iss validation"
                        }
                      ],
                      "body": null,
                      "caption": "Validate signature, exp, and iss.",
                      "callToAction": "Comment if you want the Spring config guide.",
                      "hashtags": ["#Java", "#SpringBoot"],
                      "estimatedDurationSeconds": 35
                    },
                    {
                      "platform": "LINKEDIN_POST",
                      "title": null,
                      "hook": "Signature verification alone doesn't isolate issuers.",
                      "sections": [],
                      "body": "Configure JwtValidators.createDefaultWithIssuer in every microservice.",
                      "caption": null,
                      "callToAction": "How do you validate JWT claims across services?",
                      "hashtags": ["#SpringBoot", "#Security", "#Java"],
                      "estimatedDurationSeconds": null
                    }
                  ]
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(providerJson)))));

        String payload = """
                {
                  "libraryItemId": "%s",
                  "targetPlatforms": ["YOUTUBE_SHORT", "LINKEDIN_POST"],
                  "niche": "  Java Backend  ",
                  "targetAudience": "  Spring Boot developers ",
                  "brandVoice": "  Direct and practical  "
                }
                """.formatted(itemId);

        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceLibraryItemId").value(itemId.toString()))
                .andExpect(jsonPath("$.sourceType").value("SCRIPT"))
                .andExpect(jsonPath("$.sourceTitle").value("JWT Validation Mistakes"))
                .andExpect(jsonPath("$.language").value("English"))
                .andExpect(jsonPath("$.outputs", hasSize(2)))
                .andExpect(jsonPath("$.outputs[0].platform").value("YOUTUBE_SHORT"))
                .andExpect(jsonPath("$.outputs[0].sections", hasSize(1)))
                .andExpect(jsonPath("$.outputs[0].estimatedDurationSeconds").value(35))
                .andExpect(jsonPath("$.outputs[1].platform").value("LINKEDIN_POST"))
                .andExpect(jsonPath("$.outputs[1].body").isNotEmpty());

        verify(contentLibraryClient).fetchLibraryItem(itemId, token);
        verify(chatModel).call(any(Prompt.class));
    }

    @Test
    void repurposeWithValidInlineSourceSucceedsWithoutCallingContentService() throws Exception {
        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String providerJson = """
                {
                  "outputs": [
                    {
                      "platform": "INSTAGRAM_REEL",
                      "title": "JWT Issuer Mistake",
                      "hook": "This JWT oversight silently breaks multi-service auth.",
                      "sections": [
                        {
                          "label": "Hook",
                          "spokenText": "This JWT oversight silently breaks multi-service auth.",
                          "visualSuggestion": "Face cam with bold caption overlay"
                        }
                      ],
                      "body": null,
                      "caption": "Always verify issuer claims.",
                      "callToAction": "Save this checklist.",
                      "hashtags": ["#SpringSecurity", "#Java"],
                      "estimatedDurationSeconds": 25
                    },
                    {
                      "platform": "INSTAGRAM_CAPTION",
                      "title": null,
                      "hook": "Checking the signature is only half the check.",
                      "sections": [],
                      "body": "Verify exp and iss on every downstream microservice.",
                      "caption": null,
                      "callToAction": "Share with your backend team.",
                      "hashtags": ["#Backend", "#APISecurity"],
                      "estimatedDurationSeconds": null
                    }
                  ]
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(providerJson)))));

        String payload = """
                {
                  "sourceType": "HOOK",
                  "sourceTitle": "  Stop Skipping Issuer Checks  ",
                  "sourceContent": "  Signature checks alone leave microservices exposed across issuers.  ",
                  "targetPlatforms": ["INSTAGRAM_REEL", "INSTAGRAM_CAPTION"],
                  "language": "  Hindi  ",
                  "additionalInstructions": "  Keep concise  "
                }
                """;

        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceLibraryItemId").doesNotExist())
                .andExpect(jsonPath("$.sourceType").value("HOOK"))
                .andExpect(jsonPath("$.sourceTitle").value("Stop Skipping Issuer Checks"))
                .andExpect(jsonPath("$.language").value("Hindi"))
                .andExpect(jsonPath("$.outputs", hasSize(2)))
                .andExpect(jsonPath("$.outputs[0].platform").value("INSTAGRAM_REEL"))
                .andExpect(jsonPath("$.outputs[1].platform").value("INSTAGRAM_CAPTION"));

        verifyNoInteractions(contentLibraryClient);
        verify(chatModel).call(any(Prompt.class));
    }

    @Test
    void rejectsInvalidSourceCombinations() throws Exception {
        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        UUID itemId = UUID.randomUUID();

        // Both libraryItemId and inline fields supplied
        String bothSourcesPayload = """
                {
                  "libraryItemId": "%s",
                  "sourceType": "SCRIPT",
                  "sourceContent": "Inline text too",
                  "targetPlatforms": ["LINKEDIN_POST"]
                }
                """.formatted(itemId);
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bothSourcesPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("not both")));

        // libraryItemId paired with inline sourceTitle only is also rejected
        String libraryPlusTitlePayload = """
                {
                  "libraryItemId": "%s",
                  "sourceTitle": "Unexpected inline title",
                  "targetPlatforms": ["LINKEDIN_POST"]
                }
                """.formatted(itemId);
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(libraryPlusTitlePayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("not both")));

        // Neither source supplied
        String noSourcePayload = """
                {
                  "targetPlatforms": ["LINKEDIN_POST"]
                }
                """;
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(noSourcePayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("must be provided")));

        // Missing inline sourceType
        String missingSourceTypePayload = """
                {
                  "sourceContent": "Some script body",
                  "targetPlatforms": ["YOUTUBE_SHORT"]
                }
                """;
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingSourceTypePayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("sourceType")));

        // Blank inline sourceContent
        String blankSourceContentPayload = """
                {
                  "sourceType": "SCRIPT",
                  "sourceContent": "   ",
                  "targetPlatforms": ["YOUTUBE_SHORT"]
                }
                """;
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(blankSourceContentPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("non-blank sourceContent")));

        verifyNoInteractions(contentLibraryClient);
    }

    @Test
    void rejectsInvalidPlatformsAndOversizedFields() throws Exception {
        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        // Empty platforms
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceType": "OTHER",
                                  "sourceContent": "Valid content",
                                  "targetPlatforms": []
                                }
                                """))
                .andExpect(status().isBadRequest());

        // More than 4 platforms
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceType": "OTHER",
                                  "sourceContent": "Valid content",
                                  "targetPlatforms": [
                                    "INSTAGRAM_REEL",
                                    "YOUTUBE_SHORT",
                                    "LINKEDIN_POST",
                                    "INSTAGRAM_CAPTION",
                                    "YOUTUBE_SHORT"
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Duplicate platforms (size 2)
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceType": "OTHER",
                                  "sourceContent": "Valid content",
                                  "targetPlatforms": ["LINKEDIN_POST", "LINKEDIN_POST"]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("unique")));

        // Null inside targetPlatforms
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceType": "OTHER",
                                  "sourceContent": "Valid content",
                                  "targetPlatforms": [null]
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Invalid platform enum value
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceType": "OTHER",
                                  "sourceContent": "Valid content",
                                  "targetPlatforms": ["UNKNOWN_PLATFORM"]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or invalid request body"));

        // Oversized content and optional fields
        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceType": "SCRIPT",
                                  "sourceTitle": "%s",
                                  "sourceContent": "%s",
                                  "targetPlatforms": ["YOUTUBE_SHORT"],
                                  "targetAudience": "%s",
                                  "brandVoice": "%s",
                                  "additionalInstructions": "%s"
                                }
                                """.formatted(
                                "T".repeat(201),
                                "C".repeat(10001),
                                "A".repeat(301),
                                "B".repeat(501),
                                "I".repeat(501)
                        )))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("sourceTitle")))
                .andExpect(jsonPath("$.message").value(containsString("sourceContent")))
                .andExpect(jsonPath("$.message").value(containsString("targetAudience")))
                .andExpect(jsonPath("$.message").value(containsString("brandVoice")))
                .andExpect(jsonPath("$.message").value(containsString("additionalInstructions")));

        verifyNoInteractions(contentLibraryClient);
    }

    @Test
    void mapsContentServiceNotFoundAndUpstreamFailuresSafely() throws Exception {
        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        UUID missingItemId = UUID.randomUUID();
        UUID failingItemId = UUID.randomUUID();

        when(contentLibraryClient.fetchLibraryItem(missingItemId, token))
                .thenThrow(new ResourceNotFoundException("Content library item not found"));

        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "libraryItemId": "%s",
                                  "targetPlatforms": ["YOUTUBE_SHORT"]
                                }
                                """.formatted(missingItemId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Content library item not found"));

        when(contentLibraryClient.fetchLibraryItem(failingItemId, token))
                .thenThrow(new AiGenerationException("Failed to retrieve content library item. Please try again later."));

        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "libraryItemId": "%s",
                                  "targetPlatforms": ["YOUTUBE_SHORT"]
                                }
                                """.formatted(failingItemId)))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("Failed to retrieve content library item. Please try again later."))
                .andExpect(jsonPath("$.message").value(not(containsString(token))))
                .andExpect(jsonPath("$.message").value(not(containsString("8082"))));
    }

    @Test
    void returnsSafeBadGatewayWhenGeminiFailsOrReturnsMalformedOutput() throws Exception {
        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        String validBody = """
                {
                  "sourceType": "SCRIPT",
                  "sourceContent": "Never expose stack traces or provider keys.",
                  "targetPlatforms": ["LINKEDIN_POST"]
                }
                """;

        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Gemini internal error with key AIzaLeakedKey888"));

        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("Failed to repurpose content. Please try again later."))
                .andExpect(jsonPath("$.message").value(not(containsString("AIzaLeakedKey888"))))
                .andExpect(jsonPath("$.message").value(not(containsString("Gemini"))));

        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{\"outputs\":[]}")))));

        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("Failed to repurpose content. Please try again later."));
    }

    @Test
    void missingAndInvalidJwtReturnUnauthorized() throws Exception {
        String body = """
                {
                  "sourceType": "HOOK",
                  "sourceContent": "Sample hook",
                  "targetPlatforms": ["INSTAGRAM_REEL"]
                }
                """;

        mockMvc.perform(post("/api/generations/repurpose")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(post("/api/generations/repurpose")
                        .header("Authorization", "Bearer invalid-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(contentLibraryClient);
    }

    private String createToken(
            UUID userId,
            String email,
            String issuer,
            Instant expiresAt,
            JwtEncoder encoder
    ) {
        Instant issuedAt = expiresAt.minusSeconds(900);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(userId.toString())
                .claim("email", email)
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
