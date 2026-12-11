package com.crewmate.content.controller;

import com.crewmate.content.entity.CalendarEntry;
import com.crewmate.content.entity.CalendarStatus;
import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.entity.Idea;
import com.crewmate.content.entity.IdeaStatus;
import com.crewmate.content.entity.RepurposedPlatform;
import com.crewmate.content.repository.CalendarEntryRepository;
import com.crewmate.content.repository.ContentLibraryRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CalendarControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CalendarEntryRepository calendarEntryRepository;

    @Autowired
    private IdeaRepository ideaRepository;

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
        calendarEntryRepository.deleteAll();
        ideaRepository.deleteAll();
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
    void createRetrieveUpdateStatusAndDeleteCalendarEntry() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        Idea ownedIdea = saveIdea(userId, "JWT Pitfalls");
        ContentLibraryItem ownedItem = saveLibraryItem(userId, "JWT Script");

        String createPayload = """
                {
                  "title": "  YouTube Short: JWT Pitfalls  ",
                  "scheduledAt": "2026-12-10T14:30:00Z",
                  "platform": "YouTube",
                  "ideaId": "%s",
                  "libraryItemId": "%s",
                  "notes": "Film in studio"
                }
                """.formatted(ownedIdea.getId(), ownedItem.getId());

        MvcResult result = mockMvc.perform(post("/api/calendar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.title").value("YouTube Short: JWT Pitfalls"))
                .andExpect(jsonPath("$.platform").value("YouTube"))
                .andExpect(jsonPath("$.status").value("PLANNED"))
                .andExpect(jsonPath("$.ideaId").value(ownedIdea.getId().toString()))
                .andExpect(jsonPath("$.libraryItemId").value(ownedItem.getId().toString()))
                .andExpect(jsonPath("$.notes").value("Film in studio"))
                .andReturn();

        JsonNode created = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID entryId = UUID.fromString(created.get("id").asString());

        mockMvc.perform(get("/api/calendar/{id}", entryId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(entryId.toString()))
                .andExpect(jsonPath("$.title").value("YouTube Short: JWT Pitfalls"));

        String updatePayload = """
                {
                  "title": "Instagram Reel: JWT Pitfalls",
                  "scheduledAt": "2026-12-12T16:00:00Z",
                  "platform": "Instagram",
                  "status": "READY",
                  "ideaId": "%s",
                  "notes": "Edited captions ready"
                }
                """.formatted(ownedIdea.getId());

        mockMvc.perform(put("/api/calendar/{id}", entryId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Instagram Reel: JWT Pitfalls"))
                .andExpect(jsonPath("$.platform").value("Instagram"))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.libraryItemId").doesNotExist())
                .andExpect(jsonPath("$.notes").value("Edited captions ready"));

        mockMvc.perform(patch("/api/calendar/{id}/status", entryId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mockMvc.perform(delete("/api/calendar/{id}", entryId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(calendarEntryRepository.findByIdAndUserId(entryId, userId)).isEmpty();

        mockMvc.perform(get("/api/calendar/{id}", entryId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void listSupportsDateRangeStatusPaginationAndAscendingSorting() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        saveEntry(userId, "Third Entry", Instant.parse("2026-12-20T10:00:00Z"), CalendarStatus.READY);
        saveEntry(userId, "First Entry", Instant.parse("2026-12-05T10:00:00Z"), CalendarStatus.PLANNED);
        saveEntry(userId, "Second Entry", Instant.parse("2026-12-12T10:00:00Z"), CalendarStatus.READY);
        saveEntry(otherUserId, "Other User Entry", Instant.parse("2026-12-11T10:00:00Z"), CalendarStatus.READY);

        // Ascending order + pagination
        mockMvc.perform(get("/api/calendar")
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].title").value("First Entry"))
                .andExpect(jsonPath("$.content[1].title").value("Second Entry"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));

        // Status + date range filter
        mockMvc.perform(get("/api/calendar")
                        .param("status", "READY")
                        .param("from", "2026-12-10T00:00:00Z")
                        .param("to", "2026-12-18T00:00:00Z")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("Second Entry"))
                .andExpect(jsonPath("$.content[0].status").value("READY"));
    }

    @Test
    void crossUserAccessAndForeignLinkedContentAreBlockedWithNotFound() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenB = createToken(userB, "b@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        Idea userAIdea = saveIdea(userA, "User A Idea");
        ContentLibraryItem userALibrary = saveLibraryItem(userA, "User A Hook");
        CalendarEntry userAEntry = saveEntry(userA, "User A Scheduled Video", Instant.parse("2026-12-10T10:00:00Z"), CalendarStatus.PLANNED);

        mockMvc.perform(get("/api/calendar")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        mockMvc.perform(get("/api/calendar/{id}", userAEntry.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/calendar/{id}", userAEntry.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Hijacked",
                                  "scheduledAt": "2026-12-15T10:00:00Z"
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/calendar/{id}/status", userAEntry.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/calendar/{id}", userAEntry.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // User B cannot reference User A's ideaId or libraryItemId
        mockMvc.perform(post("/api/calendar")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Cross-user idea link attempt",
                                  "scheduledAt": "2026-12-15T10:00:00Z",
                                  "ideaId": "%s"
                                }
                                """.formatted(userAIdea.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Referenced idea not found"));

        mockMvc.perform(post("/api/calendar")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Cross-user library link attempt",
                                  "scheduledAt": "2026-12-15T10:00:00Z",
                                  "libraryItemId": "%s"
                                }
                                """.formatted(userALibrary.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Referenced content item not found"));

        assertThat(calendarEntryRepository.count()).isEqualTo(1);
    }

    @Test
    void invalidRequestDataReturnsBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        mockMvc.perform(post("/api/calendar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "scheduledAt": null
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andExpect(jsonPath("$.message").value(containsString("scheduledAt")));

        mockMvc.perform(post("/api/calendar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Valid Title",
                                  "scheduledAt": "2026-12-10T10:00:00Z",
                                  "status": "ARCHIVED"
                                }
                                """))
                .andExpect(status().isBadRequest());

        CalendarEntry entry = saveEntry(userId, "Status Validation", Instant.parse("2026-12-10T10:00:00Z"), CalendarStatus.PLANNED);

        mockMvc.perform(patch("/api/calendar/{id}/status", entry.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/calendar")
                        .param("from", "2026-12-20T00:00:00Z")
                        .param("to", "2026-12-10T00:00:00Z")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("from")));

        mockMvc.perform(get("/api/calendar")
                        .param("from", "not-a-date")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingOrInvalidJwtIsRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/calendar"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/calendar"));

        mockMvc.perform(get("/api/calendar")
                        .header("Authorization", "Bearer invalid-jwt"))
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
        mockMvc.perform(get("/api/calendar")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void calendarEntryCanLinkOwnedRepurposedLibraryItemAndBlocksForeignOne() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenA = createToken(userA, "a@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        String tokenB = createToken(userB, "b@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        ContentLibraryItem repurposed = new ContentLibraryItem();
        repurposed.setUserId(userA);
        repurposed.setTitle("Repurposed LinkedIn Post");
        repurposed.setContentType(ContentType.REPURPOSED);
        repurposed.setPlatform(RepurposedPlatform.LINKEDIN_POST);
        repurposed.setHook("Opening");
        repurposed.setBody("Body");
        repurposed.setCallToAction("CTA");
        repurposed.setHashtagsJson("[]");
        repurposed.setContent("Opening\n\nBody\n\nCTA");
        repurposed = contentLibraryRepository.saveAndFlush(repurposed);

        mockMvc.perform(post("/api/calendar")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Publish LinkedIn Post",
                                  "scheduledAt": "2026-12-15T10:00:00Z",
                                  "platform": "LinkedIn",
                                  "libraryItemId": "%s"
                                }
                                """.formatted(repurposed.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.libraryItemId").value(repurposed.getId().toString()));

        mockMvc.perform(post("/api/calendar")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Hijacked Repurposed Post",
                                  "scheduledAt": "2026-12-15T10:00:00Z",
                                  "libraryItemId": "%s"
                                }
                                """.formatted(repurposed.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Referenced content item not found"));
    }

    private Idea saveIdea(UUID userId, String title) {
        Idea idea = new Idea();
        idea.setUserId(userId);
        idea.setTitle(title);
        idea.setStatus(IdeaStatus.IDEA);
        return ideaRepository.saveAndFlush(idea);
    }

    private ContentLibraryItem saveLibraryItem(UUID userId, String title) {
        ContentLibraryItem item = new ContentLibraryItem();
        item.setUserId(userId);
        item.setTitle(title);
        item.setContentType(ContentType.SCRIPT);
        item.setContent("Sample script content");
        return contentLibraryRepository.saveAndFlush(item);
    }

    private CalendarEntry saveEntry(UUID userId, String title, Instant scheduledAt, CalendarStatus status) {
        CalendarEntry entry = new CalendarEntry();
        entry.setUserId(userId);
        entry.setTitle(title);
        entry.setScheduledAt(scheduledAt);
        entry.setPlatform("YouTube");
        entry.setStatus(status);
        return calendarEntryRepository.saveAndFlush(entry);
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
