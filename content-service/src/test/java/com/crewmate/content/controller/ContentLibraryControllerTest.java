package com.crewmate.content.controller;

import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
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
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContentLibraryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ContentLibraryRepository contentLibraryRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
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
    void createAndRetrieveSavedContentPersistsInDatabase() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String createPayload = """
                {
                  "title": "  Microservice Auth Hook  ",
                  "contentType": "HOOK",
                  "content": "  This one JWT mistake silently breaks service-to-service auth.  "
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/library")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.title").value("Microservice Auth Hook"))
                .andExpect(jsonPath("$.contentType").value("HOOK"))
                .andExpect(jsonPath("$.content").value("This one JWT mistake silently breaks service-to-service auth."))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andReturn();

        JsonNode created = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID itemId = UUID.fromString(created.get("id").asString());

        ContentLibraryItem saved = contentLibraryRepository.findByIdAndUserId(itemId, userId).orElseThrow();
        assertThat(saved.getContentType()).isEqualTo(ContentType.HOOK);

        mockMvc.perform(get("/api/library/{id}", itemId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId.toString()))
                .andExpect(jsonPath("$.title").value("Microservice Auth Hook"))
                .andExpect(jsonPath("$.contentType").value("HOOK"));
    }

    @Test
    void listLibrarySupportsPaginationAndContentTypeFiltering() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        saveItem(userId, "Hook 1", ContentType.HOOK, "Hook body 1");
        saveItem(userId, "Script 1", ContentType.SCRIPT, "Script body 1");
        saveItem(userId, "Script 2", ContentType.SCRIPT, "Script body 2");
        saveItem(otherUserId, "Other User Script", ContentType.SCRIPT, "Other body");

        mockMvc.perform(get("/api/library")
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));

        mockMvc.perform(get("/api/library")
                        .param("contentType", "SCRIPT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].contentType").value("SCRIPT"))
                .andExpect(jsonPath("$.content[1].contentType").value("SCRIPT"));
    }

    @Test
    void updateAndDeleteSavedContentWorkForOwner() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        ContentLibraryItem existing = saveItem(userId, "Draft Script", ContentType.SCRIPT, "Initial spoken lines");

        String partialTitleUpdate = """
                {
                  "title": "Refined Script Title"
                }
                """;

        mockMvc.perform(put("/api/library/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partialTitleUpdate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Refined Script Title"))
                .andExpect(jsonPath("$.content").value("Initial spoken lines"));

        String fullUpdate = """
                {
                  "title": "Final Script Title",
                  "content": "Final opening, problem, fix, and CTA."
                }
                """;

        mockMvc.perform(put("/api/library/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fullUpdate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Final Script Title"))
                .andExpect(jsonPath("$.content").value("Final opening, problem, fix, and CTA."));

        mockMvc.perform(delete("/api/library/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(contentLibraryRepository.findByIdAndUserId(existing.getId(), userId)).isEmpty();

        mockMvc.perform(get("/api/library/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Content item not found"));
    }

    @Test
    void userIsolationBlocksReadingUpdatingOrDeletingAnotherUsersContent() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenB = createToken(userB, "b@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        ContentLibraryItem userAItem = saveItem(userA, "User A Hook", ContentType.HOOK, "User A private hook");

        mockMvc.perform(get("/api/library")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/library/{id}", userAItem.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Content item not found"));

        mockMvc.perform(put("/api/library/{id}", userAItem.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hijacked\",\"content\":\"Overwritten\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(delete("/api/library/{id}", userAItem.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        ContentLibraryItem intact = contentLibraryRepository.findByIdAndUserId(userAItem.getId(), userA).orElseThrow();
        assertThat(intact.getTitle()).isEqualTo("User A Hook");
        assertThat(intact.getContent()).isEqualTo("User A private hook");
    }

    @Test
    void validationErrorsReturnBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String invalidCreate = """
                {
                  "title": "   ",
                  "contentType": null,
                  "content": ""
                }
                """;

        mockMvc.perform(post("/api/library")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidCreate))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andExpect(jsonPath("$.message").value(containsString("contentType")))
                .andExpect(jsonPath("$.message").value(containsString("content")))
                .andExpect(jsonPath("$.path").value("/api/library"));

        String invalidEnum = """
                {
                  "title": "Valid Title",
                  "contentType": "PODCAST",
                  "content": "Valid content"
                }
                """;

        mockMvc.perform(post("/api/library")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidEnum))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        ContentLibraryItem existing = saveItem(userId, "Valid Item", ContentType.HOOK, "Valid hook");

        mockMvc.perform(put("/api/library/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/library/{id}", "invalid-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void authenticationRequiredOnAllLibraryEndpoints() throws Exception {
        UUID randomId = UUID.randomUUID();

        mockMvc.perform(get("/api/library"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/library"));

        mockMvc.perform(post("/api/library")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"T\",\"contentType\":\"HOOK\",\"content\":\"C\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/library/{id}", randomId)
                        .header("Authorization", "Bearer invalid-token"))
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
        mockMvc.perform(get("/api/library")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());

        SecretKeySpec wrongKey = new SecretKeySpec(
                "wrong-secret-key-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        JwtEncoder wrongEncoder = NimbusJwtEncoder.withSecretKey(wrongKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
        String wrongSigToken = createToken(
                UUID.randomUUID(),
                "wrong@example.com",
                jwtIssuer,
                Instant.now().plusSeconds(900),
                wrongEncoder
        );
        mockMvc.perform(get("/api/library")
                        .header("Authorization", "Bearer " + wrongSigToken))
                .andExpect(status().isUnauthorized());
    }

    private ContentLibraryItem saveItem(UUID userId, String title, ContentType type, String content) {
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
