package com.crewmate.content.controller;

import com.crewmate.content.entity.Idea;
import com.crewmate.content.entity.IdeaStatus;
import com.crewmate.content.repository.IdeaRepository;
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
class IdeaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IdeaRepository ideaRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        ideaRepository.deleteAll();
        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void createAndRetrieveIdeaPersistsInDatabase() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String createPayload = """
                {
                  "title": "  Spring Boot Microservices Series  ",
                  "description": "  Break down JWT auth and isolated schemas  ",
                  "category": "  Backend Engineering  "
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/ideas")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.title").value("Spring Boot Microservices Series"))
                .andExpect(jsonPath("$.description").value("Break down JWT auth and isolated schemas"))
                .andExpect(jsonPath("$.category").value("Backend Engineering"))
                .andExpect(jsonPath("$.status").value("IDEA"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andReturn();

        JsonNode createdBody = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID ideaId = UUID.fromString(createdBody.get("id").asString());

        Idea saved = ideaRepository.findByIdAndUserId(ideaId, userId).orElseThrow();
        assertThat(saved.getTitle()).isEqualTo("Spring Boot Microservices Series");
        assertThat(saved.getStatus()).isEqualTo(IdeaStatus.IDEA);

        mockMvc.perform(get("/api/ideas/{id}", ideaId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ideaId.toString()))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.title").value("Spring Boot Microservices Series"));
    }

    @Test
    void listIdeasSupportsPaginationAndStatusFilter() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        saveIdea(userId, "Idea 1", IdeaStatus.IDEA);
        saveIdea(userId, "Planned 1", IdeaStatus.PLANNED);
        saveIdea(userId, "Planned 2", IdeaStatus.PLANNED);
        saveIdea(otherUserId, "Other User Planned", IdeaStatus.PLANNED);

        mockMvc.perform(get("/api/ideas")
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

        mockMvc.perform(get("/api/ideas")
                        .param("status", "PLANNED")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].status").value("PLANNED"))
                .andExpect(jsonPath("$.content[1].status").value("PLANNED"));
    }

    @Test
    void updateIdeaUpdatesFieldsAndPersists() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        Idea existing = saveIdea(userId, "Draft Idea", IdeaStatus.IDEA);

        String updatePayload = """
                {
                  "title": "Refined Video Script Idea",
                  "description": "Updated hook and outline",
                  "category": "YouTube",
                  "status": "IN_PROGRESS"
                }
                """;

        mockMvc.perform(put("/api/ideas/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(existing.getId().toString()))
                .andExpect(jsonPath("$.title").value("Refined Video Script Idea"))
                .andExpect(jsonPath("$.description").value("Updated hook and outline"))
                .andExpect(jsonPath("$.category").value("YouTube"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        Idea updated = ideaRepository.findByIdAndUserId(existing.getId(), userId).orElseThrow();
        assertThat(updated.getTitle()).isEqualTo("Refined Video Script Idea");
        assertThat(updated.getStatus()).isEqualTo(IdeaStatus.IN_PROGRESS);
    }

    @Test
    void deleteIdeaRemovesRecordAndReturnsNotFoundAfterwards() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        Idea existing = saveIdea(userId, "Idea To Delete", IdeaStatus.COMPLETED);

        mockMvc.perform(delete("/api/ideas/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(ideaRepository.findByIdAndUserId(existing.getId(), userId)).isEmpty();

        mockMvc.perform(get("/api/ideas/{id}", existing.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Idea not found"));
    }

    @Test
    void userIsolationBlocksReadingUpdatingOrDeletingAnotherUsersIdea() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenB = createToken(userB, "b@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        Idea userAIdea = saveIdea(userA, "User A Secret Idea", IdeaStatus.PLANNED);

        mockMvc.perform(get("/api/ideas")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/ideas/{id}", userAIdea.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Idea not found"));

        String overwritePayload = """
                {
                  "title": "Hijacked Title",
                  "description": "Attempted overwrite",
                  "category": "Hack",
                  "status": "COMPLETED"
                }
                """;

        mockMvc.perform(put("/api/ideas/{id}", userAIdea.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overwritePayload))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(delete("/api/ideas/{id}", userAIdea.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        Idea intact = ideaRepository.findByIdAndUserId(userAIdea.getId(), userA).orElseThrow();
        assertThat(intact.getTitle()).isEqualTo("User A Secret Idea");
        assertThat(intact.getStatus()).isEqualTo(IdeaStatus.PLANNED);
    }

    @Test
    void missingOrInvalidJwtIsRejectedWithUnauthorized() throws Exception {
        UUID randomId = UUID.randomUUID();

        mockMvc.perform(get("/api/ideas"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/ideas"));

        mockMvc.perform(post("/api/ideas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Test\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/ideas/{id}", randomId)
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
        mockMvc.perform(get("/api/ideas")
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
        mockMvc.perform(get("/api/ideas")
                        .header("Authorization", "Bearer " + wrongSigToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidRequestFieldsAreRejectedWithBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String invalidPayload = """
                {
                  "title": "   ",
                  "description": "Some description"
                }
                """;

        mockMvc.perform(post("/api/ideas")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andExpect(jsonPath("$.path").value("/api/ideas"));

        mockMvc.perform(get("/api/ideas/{id}", "not-a-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertThat(ideaRepository.count()).isZero();
    }

    private Idea saveIdea(UUID userId, String title, IdeaStatus status) {
        Idea idea = new Idea();
        idea.setUserId(userId);
        idea.setTitle(title);
        idea.setDescription("Description for " + title);
        idea.setCategory("Tech");
        idea.setStatus(status);
        return ideaRepository.saveAndFlush(idea);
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
