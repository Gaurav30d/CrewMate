package com.crewmate.userbrand.controller;

import com.crewmate.userbrand.entity.CreatorProfile;
import com.crewmate.userbrand.repository.CreatorProfileRepository;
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

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CreatorProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CreatorProfileRepository creatorProfileRepository;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        creatorProfileRepository.deleteAll();
        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void createAndUpdateOwnProfilePersistsAllFields() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String createPayload = """
                {
                  "bio": "  Sharing practical Java and AI workflows  ",
                  "niche": "Software Engineering",
                  "language": "English",
                  "targetAudience": "Backend developers and indie creators",
                  "contentPillars": ["Spring Boot", "AI Tools", "System Design"],
                  "brandVoice": "Clear, pragmatic, and encouraging",
                  "brandPreferences": "Avoid clickbait; prefer code examples"
                }
                """;

        mockMvc.perform(put("/api/profiles/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.bio").value("Sharing practical Java and AI workflows"))
                .andExpect(jsonPath("$.niche").value("Software Engineering"))
                .andExpect(jsonPath("$.language").value("English"))
                .andExpect(jsonPath("$.targetAudience").value("Backend developers and indie creators"))
                .andExpect(jsonPath("$.contentPillars", hasSize(3)))
                .andExpect(jsonPath("$.contentPillars[0]").value("Spring Boot"))
                .andExpect(jsonPath("$.contentPillars[1]").value("AI Tools"))
                .andExpect(jsonPath("$.contentPillars[2]").value("System Design"))
                .andExpect(jsonPath("$.brandVoice").value("Clear, pragmatic, and encouraging"))
                .andExpect(jsonPath("$.brandPreferences").value("Avoid clickbait; prefer code examples"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists());

        CreatorProfile stored = creatorProfileRepository.findByUserId(userId).orElseThrow();
        assertThat(stored.getNiche()).isEqualTo("Software Engineering");
        assertThat(stored.getContentPillars()).containsExactly("Spring Boot", "AI Tools", "System Design");

        String updatePayload = """
                {
                  "bio": "Updated creator bio",
                  "niche": "Developer Productivity",
                  "language": "English",
                  "targetAudience": "Full-stack builders",
                  "contentPillars": ["Java 21", "Microservices"],
                  "brandVoice": "Direct and technical",
                  "brandPreferences": "Focus on real-world architectures"
                }
                """;

        mockMvc.perform(put("/api/profiles/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(stored.getId().toString()))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.bio").value("Updated creator bio"))
                .andExpect(jsonPath("$.niche").value("Developer Productivity"))
                .andExpect(jsonPath("$.contentPillars", hasSize(2)))
                .andExpect(jsonPath("$.contentPillars[0]").value("Java 21"))
                .andExpect(jsonPath("$.contentPillars[1]").value("Microservices"))
                .andExpect(jsonPath("$.brandVoice").value("Direct and technical"))
                .andExpect(jsonPath("$.brandPreferences").value("Focus on real-world architectures"));

        assertThat(creatorProfileRepository.count()).isEqualTo(1);
    }

    @Test
    void retrieveExistingProfileAndNotFoundWhenMissing() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "alice@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Creator profile not found"))
                .andExpect(jsonPath("$.path").value("/api/profiles/me"));

        String payload = """
                {
                  "bio": "Design systems educator",
                  "niche": "UI Engineering",
                  "language": "English",
                  "targetAudience": "Frontend engineers",
                  "contentPillars": ["CSS Architecture", "Accessibility"],
                  "brandVoice": "Friendly and visual",
                  "brandPreferences": "Short breakdowns with diagrams"
                }
                """;

        mockMvc.perform(put("/api/profiles/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.niche").value("UI Engineering"))
                .andExpect(jsonPath("$.contentPillars", hasSize(2)))
                .andExpect(jsonPath("$.brandVoice").value("Friendly and visual"));
    }

    @Test
    void userIsolationPreventsAccessingOrModifyingAnotherUsersProfile() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenA = createToken(userA, "a@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        String tokenB = createToken(userB, "b@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String payloadA = """
                {
                  "bio": "User A bio",
                  "niche": "Fitness",
                  "language": "English",
                  "targetAudience": "Beginners",
                  "contentPillars": ["Strength", "Nutrition"],
                  "brandVoice": "Motivational",
                  "brandPreferences": "Short videos"
                }
                """;

        String payloadB = """
                {
                  "bio": "User B bio",
                  "niche": "Finance",
                  "language": "Spanish",
                  "targetAudience": "Freelancers",
                  "contentPillars": ["Taxes", "Budgeting"],
                  "brandVoice": "Analytical",
                  "brandPreferences": "Threads and templates"
                }
                """;

        mockMvc.perform(put("/api/profiles/me")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadA))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/profiles/me")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadB))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userB.toString()))
                .andExpect(jsonPath("$.niche").value("Finance"));

        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userA.toString()))
                .andExpect(jsonPath("$.bio").value("User A bio"))
                .andExpect(jsonPath("$.niche").value("Fitness"));

        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userB.toString()))
                .andExpect(jsonPath("$.bio").value("User B bio"))
                .andExpect(jsonPath("$.niche").value("Finance"));
    }

    @Test
    void missingOrInvalidJwtIsRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/profiles/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/profiles/me"));

        mockMvc.perform(put("/api/profiles/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer invalid-token-value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required or the token is invalid"))
                .andExpect(jsonPath("$.message").value(not(containsString("Nimbus"))));

        UUID userId = UUID.randomUUID();
        String expiredToken = createToken(
                userId,
                "expired@example.com",
                jwtIssuer,
                Instant.now().minusSeconds(60),
                testJwtEncoder
        );
        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        String wrongIssuerToken = createToken(
                userId,
                "wrong-iss@example.com",
                "other-service",
                Instant.now().plusSeconds(900),
                testJwtEncoder
        );
        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + wrongIssuerToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        SecretKeySpec wrongKey = new SecretKeySpec(
                "wrong-secret-key-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        JwtEncoder wrongEncoder = NimbusJwtEncoder.withSecretKey(wrongKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
        String wrongSigToken = createToken(
                userId,
                "wrong-sig@example.com",
                jwtIssuer,
                Instant.now().plusSeconds(900),
                wrongEncoder
        );
        mockMvc.perform(get("/api/profiles/me")
                        .header("Authorization", "Bearer " + wrongSigToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void invalidRequestFieldsAreRejectedWithBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String invalidPayload = """
                {
                  "bio": "Valid bio",
                  "niche": "   ",
                  "language": "",
                  "targetAudience": "   ",
                  "contentPillars": [],
                  "brandVoice": ""
                }
                """;

        mockMvc.perform(put("/api/profiles/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("niche")))
                .andExpect(jsonPath("$.message").value(containsString("language")))
                .andExpect(jsonPath("$.message").value(containsString("targetAudience")))
                .andExpect(jsonPath("$.message").value(containsString("contentPillars")))
                .andExpect(jsonPath("$.message").value(containsString("brandVoice")))
                .andExpect(jsonPath("$.path").value("/api/profiles/me"));

        assertThat(creatorProfileRepository.count()).isZero();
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

