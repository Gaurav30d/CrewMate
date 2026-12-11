package com.crewmate.content.controller;

import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.entity.RepurposedPlatform;
import com.crewmate.content.repository.CalendarEntryRepository;
import com.crewmate.content.repository.ContentLibraryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RepurposedContentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ContentLibraryRepository contentLibraryRepository;

    @Autowired
    private CalendarEntryRepository calendarEntryRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        calendarEntryRepository.deleteAll();
        contentLibraryRepository.deleteAll();
        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void saveRetrieveUpdateAndDeleteRepurposedDraftPreservesOriginalAndKeepsLegacyLibraryCompatible() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        ContentLibraryItem sourceScript = saveSourceItem(
                userId,
                "Original Auth Script",
                ContentType.SCRIPT,
                "Original untouched script body"
        );

        String saveReelPayload = """
                {
                  "platform": "INSTAGRAM_REEL",
                  "sourceLibraryItemId": "%s",
                  "sourceType": "SCRIPT",
                  "title": "JWT Issuer Mistake",
                  "hook": "Checking the signature isn't enough.",
                  "sections": [
                    {
                      "label": "Opening",
                      "spokenText": "Checking the signature isn't enough when verifying microservice tokens.",
                      "visualSuggestion": "Face cam with bold caption"
                    },
                    {
                      "label": "Fix",
                      "spokenText": "Always validate issuer claims in JwtConfig.",
                      "visualSuggestion": "Code snippet"
                    }
                  ],
                  "body": null,
                  "caption": "Validate signature, exp, and iss.",
                  "callToAction": "Comment JWT for the checklist.",
                  "hashtags": ["#Java", "#SpringBoot"],
                  "estimatedDurationSeconds": 30
                }
                """.formatted(sourceScript.getId());

        MvcResult saveResult = mockMvc.perform(post("/api/library/repurposed")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveReelPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.contentType").value("REPURPOSED"))
                .andExpect(jsonPath("$.platform").value("INSTAGRAM_REEL"))
                .andExpect(jsonPath("$.sourceLibraryItemId").value(sourceScript.getId().toString()))
                .andExpect(jsonPath("$.sourceType").value("SCRIPT"))
                .andExpect(jsonPath("$.title").value("JWT Issuer Mistake"))
                .andExpect(jsonPath("$.sections", hasSize(2)))
                .andExpect(jsonPath("$.estimatedDurationSeconds").value(30))
                .andExpect(jsonPath("$.content").value(containsString("[Opening]")))
                .andReturn();

        UUID draftId = UUID.fromString(
                objectMapper.readTree(saveResult.getResponse().getContentAsString()).get("id").asString()
        );
        assertThat(draftId).isNotEqualTo(sourceScript.getId());

        // Legacy GET /api/library returns only HOOK/SCRIPT by default so existing clients stay compatible.
        mockMvc.perform(get("/api/library")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(sourceScript.getId().toString()))
                .andExpect(jsonPath("$.content[0].contentType").value("SCRIPT"));

        // Legacy GET /api/library/{id} still resolves repurposed item (used by AI Service & Calendar).
        mockMvc.perform(get("/api/library/{id}", draftId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contentType").value("REPURPOSED"));

        // Legacy PUT /api/library/{id} cannot overwrite a REPURPOSED item with stale structured data.
        mockMvc.perform(put("/api/library/{id}", draftId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Stale Edit\",\"content\":\"Stale text\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("/api/library/repurposed/{id}")));

        // Structured edit preserves platform & source metadata and updates synced content.
        String updateReelPayload = """
                {
                  "title": "JWT Issuer Mistake (Updated)",
                  "hook": "Edited hook line.",
                  "sections": [
                    {
                      "label": "Hook",
                      "spokenText": "Edited spoken text for recording.",
                      "visualSuggestion": "Tight close-up"
                    }
                  ],
                  "caption": "Edited companion caption.",
                  "callToAction": "Edited CTA.",
                  "hashtags": ["#AppSec", "#SpringBoot"],
                  "estimatedDurationSeconds": 25
                }
                """;
        mockMvc.perform(put("/api/library/repurposed/{id}", draftId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateReelPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("JWT Issuer Mistake (Updated)"))
                .andExpect(jsonPath("$.platform").value("INSTAGRAM_REEL"))
                .andExpect(jsonPath("$.sourceLibraryItemId").value(sourceScript.getId().toString()))
                .andExpect(jsonPath("$.sourceType").value("SCRIPT"))
                .andExpect(jsonPath("$.sections", hasSize(1)))
                .andExpect(jsonPath("$.estimatedDurationSeconds").value(25))
                .andExpect(jsonPath("$.content").value(containsString("Edited spoken text for recording.")));

        // Delete repurposed draft and verify original source item stays completely untouched.
        mockMvc.perform(delete("/api/library/repurposed/{id}", draftId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(contentLibraryRepository.findByIdAndUserId(draftId, userId)).isEmpty();
        ContentLibraryItem intactSource = contentLibraryRepository
                .findByIdAndUserId(sourceScript.getId(), userId)
                .orElseThrow();
        assertThat(intactSource.getTitle()).isEqualTo("Original Auth Script");
        assertThat(intactSource.getContent()).isEqualTo("Original untouched script body");
    }

    @Test
    void batchSaveSupportsAllFourPlatformsFilteringAndRollsBackAtomicallyOnFailure() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        ContentLibraryItem ownedSource = saveSourceItem(userId, "Owned Idea", ContentType.HOOK, "Owned hook");
        ContentLibraryItem foreignSource = saveSourceItem(otherUserId, "Foreign Script", ContentType.SCRIPT, "Secret");

        String batchPayload = """
                {
                  "drafts": [
                    {
                      "platform": "INSTAGRAM_REEL",
                      "sourceLibraryItemId": "%s",
                      "sourceType": "HOOK",
                      "title": "Reel Draft",
                      "hook": "Reel hook",
                      "sections": [{ "label": "Opening", "spokenText": "Reel line", "visualSuggestion": "Text overlay" }],
                      "caption": "Reel caption",
                      "callToAction": "Follow for more",
                      "hashtags": ["#Reels"],
                      "estimatedDurationSeconds": 25
                    },
                    {
                      "platform": "YOUTUBE_SHORT",
                      "sourceLibraryItemId": "%s",
                      "sourceType": "HOOK",
                      "title": "Short Draft",
                      "hook": "Short hook",
                      "sections": [{ "label": "Opening", "spokenText": "Short line" }],
                      "caption": "Short caption",
                      "callToAction": "Subscribe",
                      "hashtags": ["#Shorts"],
                      "estimatedDurationSeconds": 35
                    },
                    {
                      "platform": "LINKEDIN_POST",
                      "sourceLibraryItemId": "%s",
                      "sourceType": "HOOK",
                      "title": "LinkedIn Draft",
                      "hook": "LinkedIn opening line",
                      "sections": [],
                      "body": "Readable takeaways paragraph.",
                      "callToAction": "What's your take?",
                      "hashtags": ["#Java", "#Backend", "#Architecture"]
                    },
                    {
                      "platform": "INSTAGRAM_CAPTION",
                      "sourceLibraryItemId": null,
                      "sourceType": "IDEA",
                      "title": "IG Caption Draft",
                      "hook": "Quick tip for Spring Boot teams.",
                      "body": "Always test transactions with H2.",
                      "callToAction": "Save this post.",
                      "hashtags": ["#SpringBoot"]
                    }
                  ]
                }
                """.formatted(ownedSource.getId(), ownedSource.getId(), ownedSource.getId());

        mockMvc.perform(post("/api/library/repurposed/batch")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.items[0].platform").value("INSTAGRAM_REEL"))
                .andExpect(jsonPath("$.items[1].platform").value("YOUTUBE_SHORT"))
                .andExpect(jsonPath("$.items[2].platform").value("LINKEDIN_POST"))
                .andExpect(jsonPath("$.items[3].platform").value("INSTAGRAM_CAPTION"));

        // Filter by platform
        mockMvc.perform(get("/api/library/repurposed")
                        .param("platform", "YOUTUBE_SHORT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("Short Draft"));

        // Filter by sourceLibraryItemId + pagination
        mockMvc.perform(get("/api/library/repurposed")
                        .param("sourceLibraryItemId", ownedSource.getId().toString())
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        // Clear all repurposed rows, then run batch where item #1 is valid and item #2 uses foreignSource -> rollback!
        contentLibraryRepository.findAll().stream()
                .filter(i -> i.getContentType() == ContentType.REPURPOSED)
                .forEach(contentLibraryRepository::delete);

        String rollbackBatch = """
                {
                  "drafts": [
                    {
                      "platform": "LINKEDIN_POST",
                      "sourceLibraryItemId": "%s",
                      "sourceType": "HOOK",
                      "title": "Valid First Item",
                      "hook": "Hook line",
                      "body": "Valid body",
                      "callToAction": "Comment below",
                      "hashtags": ["#Java"]
                    },
                    {
                      "platform": "INSTAGRAM_CAPTION",
                      "sourceLibraryItemId": "%s",
                      "sourceType": "SCRIPT",
                      "title": "Foreign Second Item",
                      "hook": "Hook line",
                      "body": "Body",
                      "callToAction": "Save",
                      "hashtags": []
                    }
                  ]
                }
                """.formatted(ownedSource.getId(), foreignSource.getId());

        mockMvc.perform(post("/api/library/repurposed/batch")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rollbackBatch))
                .andExpect(status().isNotFound());

        long remainingRepurposedCount = contentLibraryRepository.findAll().stream()
                .filter(i -> i.getContentType() == ContentType.REPURPOSED)
                .count();
        assertThat(remainingRepurposedCount).isZero();
    }

    @Test
    void enforcesPlatformValidationAndCrossUserIsolationAndJwtSecurity() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenA = createToken(userA, "a@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        String tokenB = createToken(userB, "b@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        ContentLibraryItem userAHook = saveSourceItem(userA, "User A Hook", ContentType.HOOK, "Hook body");
        ContentLibraryItem userARepurposed = new ContentLibraryItem();
        userARepurposed.setUserId(userA);
        userARepurposed.setContentType(ContentType.REPURPOSED);
        userARepurposed.setPlatform(RepurposedPlatform.LINKEDIN_POST);
        userARepurposed.setTitle("User A Post");
        userARepurposed.setHook("Hook");
        userARepurposed.setBody("Body");
        userARepurposed.setCallToAction("CTA");
        userARepurposed.setHashtagsJson("[]");
        userARepurposed.setContent("Hook\n\nBody\n\nCTA");
        userARepurposed = contentLibraryRepository.saveAndFlush(userARepurposed);

        // Video platform with empty sections fails Bean Validation
        mockMvc.perform(post("/api/library/repurposed")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "platform": "INSTAGRAM_REEL",
                                  "title": "Bad Reel",
                                  "hook": "Hook",
                                  "sections": [],
                                  "callToAction": "Follow",
                                  "estimatedDurationSeconds": 25
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Written platform with blank body fails Bean Validation
        mockMvc.perform(post("/api/library/repurposed")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "platform": "LINKEDIN_POST",
                                  "title": "Bad Post",
                                  "hook": "Hook",
                                  "body": "   ",
                                  "callToAction": "Comment"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Legacy POST /api/library rejects REPURPOSED content type
        mockMvc.perform(post("/api/library")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Wrong Endpoint",
                                  "contentType": "REPURPOSED",
                                  "content": "Text"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Foreign sourceLibraryItemId rejected with 404
        mockMvc.perform(post("/api/library/repurposed")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "platform": "INSTAGRAM_CAPTION",
                                  "sourceLibraryItemId": "%s",
                                  "title": "Hijacked Source",
                                  "hook": "Hook",
                                  "body": "Body",
                                  "callToAction": "Save"
                                }
                                """.formatted(userAHook.getId())))
                .andExpect(status().isNotFound());

        // Cross-user GET, PUT, DELETE return 404
        mockMvc.perform(get("/api/library/repurposed/{id}", userARepurposed.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/library/repurposed/{id}", userARepurposed.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Hijacked",
                                  "hook": "Hook",
                                  "body": "Body",
                                  "callToAction": "CTA"
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/library/repurposed/{id}", userARepurposed.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // Standard HOOK item cannot be retrieved via /api/library/repurposed/{id}
        mockMvc.perform(get("/api/library/repurposed/{id}", userAHook.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNotFound());

        // Missing JWT returns 401
        mockMvc.perform(get("/api/library/repurposed"))
                .andExpect(status().isUnauthorized());
    }

    private ContentLibraryItem saveSourceItem(UUID userId, String title, ContentType type, String content) {
        ContentLibraryItem item = new ContentLibraryItem();
        item.setUserId(userId);
        item.setTitle(title);
        item.setContentType(type);
        item.setContent(content);
        return contentLibraryRepository.saveAndFlush(item);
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
