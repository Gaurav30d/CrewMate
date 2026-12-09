package com.crewmate.notification.controller;

import com.crewmate.notification.entity.Notification;
import com.crewmate.notification.entity.NotificationType;
import com.crewmate.notification.repository.NotificationRepository;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void createListMarkReadMarkAllAndDeleteNotifications() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        String token = createToken(userId, jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        String createPayload = """
                {
                  "title": "  Task Reminder: Edit Reel  ",
                  "message": "  Your video edit task is due in 2 hours.  ",
                  "type": "TASK_REMINDER",
                  "referenceId": "%s"
                }
                """.formatted(taskId);

        MvcResult createResult = mockMvc.perform(post("/api/notifications")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.title").value("Task Reminder: Edit Reel"))
                .andExpect(jsonPath("$.message").value("Your video edit task is due in 2 hours."))
                .andExpect(jsonPath("$.type").value("TASK_REMINDER"))
                .andExpect(jsonPath("$.referenceId").value(taskId.toString()))
                .andExpect(jsonPath("$.read").value(false))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.readAt").doesNotExist())
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        UUID firstId = UUID.fromString(created.get("id").asString());

        // Create a second notification slightly later so newest-first sorting is deterministic
        Thread.sleep(15);
        String secondPayload = """
                {
                  "title": "System Notice",
                  "message": "Profile synced successfully.",
                  "type": "SYSTEM"
                }
                """;
        MvcResult secondResult = mockMvc.perform(post("/api/notifications")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(secondPayload))
                .andExpect(status().isCreated())
                .andReturn();
        UUID secondId = UUID.fromString(
                objectMapper.readTree(secondResult.getResponse().getContentAsString()).get("id").asString()
        );

        // Unread count should be 2
        mockMvc.perform(get("/api/notifications/unread/count")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));

        // Paginated newest-first list
        mockMvc.perform(get("/api/notifications")
                        .param("page", "0")
                        .param("size", "1")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(secondId.toString()))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));

        // Mark first notification as read
        MvcResult readResult = mockMvc.perform(patch("/api/notifications/{id}/read", firstId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").exists())
                .andReturn();
        String firstReadAt = objectMapper.readTree(readResult.getResponse().getContentAsString())
                .get("readAt")
                .asString();

        // Idempotent repeat mark-as-read preserves original readAt
        mockMvc.perform(patch("/api/notifications/{id}/read", firstId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").value(firstReadAt));

        // Unread endpoint now returns only the second notification
        mockMvc.perform(get("/api/notifications/unread")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(secondId.toString()));

        mockMvc.perform(get("/api/notifications/unread/count")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // Mark all remaining unread as read
        mockMvc.perform(patch("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(1));

        mockMvc.perform(get("/api/notifications/unread/count")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        // Delete first notification
        mockMvc.perform(delete("/api/notifications/{id}", firstId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(notificationRepository.findByIdAndUserId(firstId, userId)).isEmpty();

        mockMvc.perform(patch("/api/notifications/{id}/read", firstId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void crossUserAccessIsBlockedAndMarkAllOnlyAffectsAuthenticatedUser() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenA = createToken(userA, jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);
        String tokenB = createToken(userB, jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        Notification userANotice = saveNotification(userA, "User A Alert", NotificationType.TASK_REMINDER, false);
        Notification userBNotice = saveNotification(userB, "User B Alert", NotificationType.CONTENT_UPDATE, false);

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(userBNotice.getId().toString()));

        mockMvc.perform(patch("/api/notifications/{id}/read", userANotice.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(delete("/api/notifications/{id}", userANotice.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // User B marks all read; User A's unread notification stays unread
        mockMvc.perform(patch("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(1));

        mockMvc.perform(get("/api/notifications/unread/count")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        Notification userAStillUnread = notificationRepository.findByIdAndUserId(userANotice.getId(), userA).orElseThrow();
        assertThat(userAStillUnread.isRead()).isFalse();
    }

    @Test
    void validationErrorsReturnBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        mockMvc.perform(post("/api/notifications")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "message": "",
                                  "type": null
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andExpect(jsonPath("$.message").value(containsString("message")))
                .andExpect(jsonPath("$.message").value(containsString("type")));

        mockMvc.perform(post("/api/notifications")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Valid Title",
                                  "message": "Valid message",
                                  "type": "INVALID_TYPE"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/notifications/{id}/read", "not-a-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingAndInvalidJwtReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/notifications"));

        mockMvc.perform(get("/api/notifications/unread/count")
                        .header("Authorization", "Bearer malformed-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required or the token is invalid"))
                .andExpect(jsonPath("$.message").value(not(containsString("Nimbus"))));

        String expiredToken = createToken(UUID.randomUUID(), jwtIssuer, Instant.now().minusSeconds(60), testJwtEncoder);
        mockMvc.perform(patch("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }

    private Notification saveNotification(UUID userId, String title, NotificationType type, boolean read) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setTitle(title);
        notification.setMessage("Message for " + title);
        notification.setType(type);
        notification.setRead(read);
        return notificationRepository.saveAndFlush(notification);
    }

    private String createToken(UUID userId, String issuer, Instant expiresAt, JwtEncoder encoder) {
        Instant issuedAt = expiresAt.minusSeconds(900);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(userId.toString())
                .claim("email", "creator@example.com")
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
