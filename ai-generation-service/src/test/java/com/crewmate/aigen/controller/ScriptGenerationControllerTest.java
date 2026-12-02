package com.crewmate.aigen.controller;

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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScriptGenerationControllerTest {

    @Autowired
    private MockMvc mockMvc;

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
    void generateScriptSucceedsWithValidJwtAndReturnsStructuredScript() throws Exception {
        String providerJson = """
                {
                  "title": "Why Your Microservice Auth Fails Silently",
                  "hook": "This one JWT mistake silently breaks service-to-service auth.",
                  "sections": [
                    {
                      "label": "Opening",
                      "spokenText": "This one JWT mistake silently breaks service-to-service auth.",
                      "visualSuggestion": "Close-up to camera with bold caption"
                    },
                    {
                      "label": "Problem",
                      "spokenText": "When one service validates the signature but skips checking the issuer claim, tokens from the wrong environment slip through.",
                      "visualSuggestion": "Screen recording of JwtConfig validator setup"
                    },
                    {
                      "label": "Fix",
                      "spokenText": "Always configure createDefaultWithIssuer so signature, expiration, and issuer are verified on every request.",
                      "visualSuggestion": "Highlight JwtValidators.createDefaultWithIssuer line"
                    }
                  ],
                  "callToAction": "Comment if you want a walkthrough of API Gateway JWT forwarding next.",
                  "estimatedDurationSeconds": 32
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(providerJson)))));

        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String requestPayload = """
                {
                  "idea": "Explain why microservice JWT validation needs issuer verification",
                  "hook": "This one JWT mistake silently breaks service-to-service auth.",
                  "niche": "Java Backend",
                  "targetAudience": "Spring Boot developers",
                  "brandVoice": "Direct and practical",
                  "language": "English",
                  "platform": "YouTube Shorts",
                  "durationSeconds": 30
                }
                """;

        mockMvc.perform(post("/api/generations/scripts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Why Your Microservice Auth Fails Silently"))
                .andExpect(jsonPath("$.hook").value("This one JWT mistake silently breaks service-to-service auth."))
                .andExpect(jsonPath("$.sections", hasSize(3)))
                .andExpect(jsonPath("$.sections[0].label").value("Opening"))
                .andExpect(jsonPath("$.sections[0].spokenText").isNotEmpty())
                .andExpect(jsonPath("$.sections[0].visualSuggestion").value("Close-up to camera with bold caption"))
                .andExpect(jsonPath("$.sections[1].label").value("Problem"))
                .andExpect(jsonPath("$.sections[2].label").value("Fix"))
                .andExpect(jsonPath("$.callToAction").value("Comment if you want a walkthrough of API Gateway JWT forwarding next."))
                .andExpect(jsonPath("$.estimatedDurationSeconds").value(32));
    }

    @Test
    void generateScriptRejectsInvalidRequestFields() throws Exception {
        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String invalidPayload = """
                {
                  "idea": "   ",
                  "hook": "",
                  "niche": "   ",
                  "durationSeconds": 5
                }
                """;

        mockMvc.perform(post("/api/generations/scripts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("idea")))
                .andExpect(jsonPath("$.message").value(containsString("hook")))
                .andExpect(jsonPath("$.message").value(containsString("niche")))
                .andExpect(jsonPath("$.message").value(containsString("durationSeconds")))
                .andExpect(jsonPath("$.path").value("/api/generations/scripts"));
    }

    @Test
    void generateScriptRejectsMissingAndInvalidJwt() throws Exception {
        String validBody = """
                {
                  "idea": "Spring AI script writer",
                  "hook": "Stop writing scripts from a blank page.",
                  "niche": "Creator Tools"
                }
                """;

        mockMvc.perform(post("/api/generations/scripts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/generations/scripts"));

        mockMvc.perform(post("/api/generations/scripts")
                        .header("Authorization", "Bearer invalid-jwt-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required or the token is invalid"))
                .andExpect(jsonPath("$.message").value(not(containsString("Nimbus"))));

        String expiredToken = createToken(
                UUID.randomUUID(),
                "expired@example.com",
                jwtIssuer,
                Instant.now().minusSeconds(60),
                testJwtEncoder
        );
        mockMvc.perform(post("/api/generations/scripts")
                        .header("Authorization", "Bearer " + expiredToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        SecretKeySpec wrongKey = new SecretKeySpec(
                "different-secret-key-at-least-32-bytes-long".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        JwtEncoder wrongEncoder = NimbusJwtEncoder.withSecretKey(wrongKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
        String wrongSigToken = createToken(
                UUID.randomUUID(),
                "wrong-sig@example.com",
                jwtIssuer,
                Instant.now().plusSeconds(900),
                wrongEncoder
        );
        mockMvc.perform(post("/api/generations/scripts")
                        .header("Authorization", "Bearer " + wrongSigToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void generateScriptHandlesAiProviderFailureSafely() throws Exception {
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Gemini upstream error with API key AIzaSecretScript999"));

        String token = createToken(UUID.randomUUID(), "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String validBody = """
                {
                  "idea": "Spring AI script writer",
                  "hook": "Stop writing scripts from a blank page.",
                  "niche": "Creator Tools"
                }
                """;

        mockMvc.perform(post("/api/generations/scripts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.error").value("Bad Gateway"))
                .andExpect(jsonPath("$.message").value("Failed to generate script. Please try again later."))
                .andExpect(jsonPath("$.message").value(not(containsString("AIzaSecretScript999"))))
                .andExpect(jsonPath("$.message").value(not(containsString("Gemini"))))
                .andExpect(jsonPath("$.path").value("/api/generations/scripts"));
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
