package com.crewmate.userbrand.controller;

import com.crewmate.userbrand.repository.BrandBrainAnalyzedVideoRepository;
import com.crewmate.userbrand.repository.BrandBrainAttributeRepository;
import com.crewmate.userbrand.repository.BrandBrainRepository;
import com.crewmate.userbrand.repository.CreatorProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BrandBrainControllerTest {

    private static final String FINGERPRINT = "a".repeat(64);
    private static final String VIDEO_HASH = "b".repeat(64);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BrandBrainRepository brandBrainRepository;

    @Autowired
    private BrandBrainAttributeRepository attributeRepository;

    @Autowired
    private BrandBrainAnalyzedVideoRepository analyzedVideoRepository;

    @Autowired
    private CreatorProfileRepository creatorProfileRepository;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    @Value("${crewmate.internal.secret}")
    private String internalSecret;

    @BeforeEach
    void setUp() {
        analyzedVideoRepository.deleteAll();
        attributeRepository.deleteAll();
        brandBrainRepository.deleteAll();
        creatorProfileRepository.deleteAll();
    }

    @Test
    void creatorEndpointsRequireAuthenticationAndReturnEmptyInitialState() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createJwt(userId);

        mockMvc.perform(get("/api/brand-brain"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/brand-brain")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(false))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.pendingAttributes").isEmpty())
                .andExpect(jsonPath("$.activeAttributes").isEmpty())
                .andExpect(jsonPath("$.rejectedAttributes").isEmpty())
                .andExpect(jsonPath("$.analyzedVideos").isEmpty());
    }

    @Test
    void internalSnapshotEndpointBlocksNormalUserJwtAndWrongSecret() throws Exception {
        UUID userId = UUID.randomUUID();
        String userToken = createJwt(userId);
        String payload = buildSnapshotJson();

        // Unauthenticated
        mockMvc.perform(put("/api/internal/brand-brain/users/{userId}/snapshot", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        // Normal user JWT alone must NOT be able to forge an AI snapshot write
        mockMvc.perform(put("/api/internal/brand-brain/users/{userId}/snapshot", userId)
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        // Wrong internal secret
        mockMvc.perform(put("/api/internal/brand-brain/users/{userId}/snapshot", userId)
                        .header("X-Internal-Secret", "wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        // Mismatched delegated user header is rejected even with valid secret
        mockMvc.perform(put("/api/internal/brand-brain/users/{userId}/snapshot", userId)
                        .header("X-Internal-Secret", internalSecret)
                        .header("X-Delegated-User-Id", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Delegated user ID does not match target userId"));

        // Missing delegated user header is rejected before persistence even with valid secret
        mockMvc.perform(put("/api/internal/brand-brain/users/{userId}/snapshot", userId)
                        .header("X-Internal-Secret", internalSecret)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required request header: X-Delegated-User-Id"));

        // Malformed or missing snapshot analysis metadata still fails strict request validation
        mockMvc.perform(put("/api/internal/brand-brain/users/{userId}/snapshot", userId)
                        .header("X-Internal-Secret", internalSecret)
                        .header("X-Delegated-User-Id", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceFingerprint": "invalid-sha256",
                                  "analysisSummary": "   ",
                                  "lastAnalyzedAt": null,
                                  "attributes": [],
                                  "analyzedVideos": []
                                }
                                """))
                .andExpect(status().isBadRequest());

        assertThat(brandBrainRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void manualCreationViaControllerLeavesAnalysisMetadataNull() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createJwt(userId);

        mockMvc.perform(post("/api/brand-brain/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "attributeType": "PILLAR",
                                  "label": "System Design"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("CREATOR_MANUAL_EDIT"))
                .andExpect(jsonPath("$.reviewStatus").value("ACCEPTED"));

        mockMvc.perform(get("/api/brand-brain")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(true))
                .andExpect(jsonPath("$.sourceFingerprint").value(nullValue()))
                .andExpect(jsonPath("$.analysisSummary").value(nullValue()))
                .andExpect(jsonPath("$.lastAnalyzedAt").value(nullValue()))
                .andExpect(jsonPath("$.activeAttributes.length()").value(1));
    }

    @Test
    void endToEndSnapshotReviewManualCreateContextAndIsolationFlow() throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        String ownerToken = createJwt(ownerId);
        String otherToken = createJwt(otherUserId);

        // Save CreatorProfile via existing endpoint to verify compatibility and context merge
        mockMvc.perform(put("/api/profiles/me")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bio": "Building scalable Java backends",
                                  "niche": "Java & Spring Boot",
                                  "language": "English",
                                  "targetAudience": "Backend Developers",
                                  "contentPillars": ["Spring Security", "Testing"],
                                  "brandVoice": "Concise and practical",
                                  "brandPreferences": "Show verified code only"
                                }
                                """))
                .andExpect(status().isCreated());

        // Save AI snapshot through internal endpoint
        String snapshotResponse = mockMvc.perform(put("/api/internal/brand-brain/users/{userId}/snapshot", ownerId)
                        .header("X-Internal-Secret", internalSecret)
                        .header("X-Delegated-User-Id", ownerId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(buildSnapshotJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(true))
                .andExpect(jsonPath("$.channelName").value("Creator Engineering"))
                .andExpect(jsonPath("$.pendingAttributes.length()").value(2))
                .andExpect(jsonPath("$.analyzedVideos.length()").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = objectMapper.readTree(snapshotResponse);
        String firstItemId = root.get("pendingAttributes").get(0).get("id").asString();
        String secondItemId = root.get("pendingAttributes").get(1).get("id").asString();

        // Owner edits first item and rejects second item
        mockMvc.perform(patch("/api/brand-brain/items/{itemId}", firstItemId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "EDIT",
                                  "label": "API Security Patterns",
                                  "description": "Creator-edited pillar description"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("EDITED"))
                .andExpect(jsonPath("$.label").value("API Security Patterns"));

        mockMvc.perform(patch("/api/brand-brain/items/{itemId}", secondItemId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "REJECT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("REJECTED"));

        // Owner creates a manual attribute
        mockMvc.perform(post("/api/brand-brain/items")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "attributeType": "CONTENT_FORMAT",
                                  "label": "Live Code Refactoring",
                                  "description": "Hands-on IDE walkthroughs",
                                  "hypothesis": false
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("CREATOR_MANUAL_EDIT"))
                .andExpect(jsonPath("$.reviewStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.confidence").value("HIGH"));

        // Duplicate manual attribute -> 409 Conflict
        mockMvc.perform(post("/api/brand-brain/items")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "attributeType": "CONTENT_FORMAT",
                                  "label": "  live   code refactoring "
                                }
                                """))
                .andExpect(status().isConflict());

        // Cross-user access -> 404 for itemId and empty BrandBrain for other user
        mockMvc.perform(patch("/api/brand-brain/items/{itemId}", firstItemId)
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "ACCEPT"
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/brand-brain")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(false));

        // Effective context merges CreatorProfile + active (EDITED + manual ACCEPTED) + rejected exclusions
        mockMvc.perform(get("/api/brand-brain/context")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creatorProfile.niche").value("Java & Spring Boot"))
                .andExpect(jsonPath("$.hasBrandBrain").value(true))
                .andExpect(jsonPath("$.activeAttributes.length()").value(2))
                .andExpect(jsonPath("$.excludedAttributes.length()").value(1))
                .andExpect(jsonPath("$.analyzedVideoIds[0]").value("yt-video-1"));
    }

    private String buildSnapshotJson() {
        return """
                {
                  "linkedSocialAccountId": "%s",
                  "channelName": "Creator Engineering",
                  "sourceFingerprint": "%s",
                  "analysisSummary": "Consistent developer education channel focusing on backend reliability.",
                  "lastAnalyzedAt": "2026-12-12T10:00:00Z",
                  "attributes": [
                    {
                      "attributeType": "PILLAR",
                      "label": "Backend Security",
                      "description": "JWT and OAuth architectures",
                      "confidence": "HIGH",
                      "hypothesis": false,
                      "evidenceSummary": "Observed in 3 uploads"
                    },
                    {
                      "attributeType": "AUDIENCE_HYPOTHESIS",
                      "label": "Junior Full-Stack Engineers",
                      "description": "Inferred viewer profile",
                      "confidence": "LOW",
                      "hypothesis": true,
                      "evidenceSummary": "Audience questions in comments"
                    }
                  ],
                  "analyzedVideos": [
                    {
                      "externalVideoId": "yt-video-1",
                      "videoTitle": "JWT Resource Server Hardening",
                      "publishedAt": "2026-12-01T12:00:00Z",
                      "contentHash": "%s",
                      "analyzedAt": "2026-12-12T10:00:00Z"
                    }
                  ]
                }
                """.formatted(UUID.randomUUID(), FINGERPRINT, VIDEO_HASH);
    }

    private String createJwt(UUID userId) throws Exception {
        long now = Instant.now().getEpochSecond();
        String headerJson = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
        String payloadJson = """
                {"sub":"%s","iss":"%s","iat":%d,"exp":%d}
                """.formatted(userId, jwtIssuer, now, now + 3600).trim();

        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String encodedHeader = encoder.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
        String encodedPayload = encoder.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = encodedHeader + "." + encodedPayload;

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = encoder.encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
        return signingInput + "." + signature;
    }
}
