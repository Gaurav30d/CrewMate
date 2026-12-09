package com.crewmate.content.controller;

import com.crewmate.content.entity.CalendarEntry;
import com.crewmate.content.entity.CalendarStatus;
import com.crewmate.content.entity.ProductionTask;
import com.crewmate.content.entity.TaskPriority;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.entity.TaskType;
import com.crewmate.content.repository.CalendarEntryRepository;
import com.crewmate.content.repository.ProductionTaskRepository;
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
import java.time.temporal.ChronoUnit;
import java.util.TimeZone;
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
class ProductionTaskControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductionTaskRepository productionTaskRepository;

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
        productionTaskRepository.deleteAll();
        calendarEntryRepository.deleteAll();

        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void createRetrieveUpdateStatusAndDeleteTask() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        CalendarEntry ownedEntry = saveCalendarEntry(userId, "YouTube Short Launch");
        Instant dueAt = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        Instant reminderAt = dueAt.minus(4, ChronoUnit.HOURS);

        String createPayload = """
                {
                  "title": "  Design Thumbnail  ",
                  "description": "  High contrast face + 3-word text  ",
                  "taskType": "THUMBNAIL",
                  "priority": "HIGH",
                  "calendarEntryId": "%s",
                  "dueAt": "%s",
                  "reminderAt": "%s"
                }
                """.formatted(ownedEntry.getId(), dueAt, reminderAt);

        MvcResult result = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.title").value("Design Thumbnail"))
                .andExpect(jsonPath("$.description").value("High contrast face + 3-word text"))
                .andExpect(jsonPath("$.taskType").value("THUMBNAIL"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.calendarEntryId").value(ownedEntry.getId().toString()))
                .andReturn();

        JsonNode created = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID taskId = UUID.fromString(created.get("id").asString());

        mockMvc.perform(get("/api/tasks/{id}", taskId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(taskId.toString()))
                .andExpect(jsonPath("$.title").value("Design Thumbnail"));

        Instant updatedDueAt = dueAt.plus(1, ChronoUnit.DAYS);
        String updatePayload = """
                {
                  "title": "Finalize Thumbnail Variants",
                  "description": "Prepare A/B options",
                  "taskType": "THUMBNAIL",
                  "priority": "MEDIUM",
                  "status": "IN_PROGRESS",
                  "calendarEntryId": "%s",
                  "dueAt": "%s",
                  "reminderAt": "%s"
                }
                """.formatted(ownedEntry.getId(), updatedDueAt, updatedDueAt.minus(2, ChronoUnit.HOURS));

        mockMvc.perform(put("/api/tasks/{id}", taskId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Finalize Thumbnail Variants"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(patch("/api/tasks/{id}/status", taskId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(delete("/api/tasks/{id}", taskId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(productionTaskRepository.findByIdAndUserId(taskId, userId)).isEmpty();

        mockMvc.perform(get("/api/tasks/{id}", taskId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void listSupportsFiltersPaginationSortingAndUpcomingOverdueQueries() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        Instant now = Instant.now();
        saveTask(userId, "Overdue Edit", TaskType.EDIT, TaskPriority.HIGH, TaskStatus.TODO, now.minus(2, ChronoUnit.DAYS));
        saveTask(userId, "Overdue Completed", TaskType.EDIT, TaskPriority.LOW, TaskStatus.COMPLETED, now.minus(3, ChronoUnit.DAYS));
        saveTask(userId, "Upcoming Later", TaskType.PUBLISH, TaskPriority.MEDIUM, TaskStatus.TODO, now.plus(5, ChronoUnit.DAYS));
        saveTask(userId, "Upcoming Soon", TaskType.RECORD, TaskPriority.HIGH, TaskStatus.IN_PROGRESS, now.plus(1, ChronoUnit.DAYS));
        saveTask(userId, "Upcoming Completed", TaskType.CAPTION, TaskPriority.LOW, TaskStatus.COMPLETED, now.plus(2, ChronoUnit.DAYS));
        saveTask(userId, "No Due Date Task", TaskType.OTHER, TaskPriority.LOW, TaskStatus.TODO, null);
        saveTask(otherUserId, "Other User Overdue", TaskType.EDIT, TaskPriority.HIGH, TaskStatus.TODO, now.minus(1, ChronoUnit.DAYS));
        saveTask(otherUserId, "Other User Upcoming", TaskType.RECORD, TaskPriority.HIGH, TaskStatus.TODO, now.plus(1, ChronoUnit.DAYS));

        // Filtered list: status=TODO & priority=HIGH & taskType=EDIT
        mockMvc.perform(get("/api/tasks")
                        .param("status", "TODO")
                        .param("priority", "HIGH")
                        .param("taskType", "EDIT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("Overdue Edit"));

        // Full list sorted by dueAt ascending with nulls last + pagination
        mockMvc.perform(get("/api/tasks")
                        .param("page", "0")
                        .param("size", "3")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(3)))
                .andExpect(jsonPath("$.content[0].title").value("Overdue Completed"))
                .andExpect(jsonPath("$.content[1].title").value("Overdue Edit"))
                .andExpect(jsonPath("$.content[2].title").value("Upcoming Soon"))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.totalPages").value(2));

        // Upcoming: incomplete tasks with dueAt >= now, sorted ascending
        mockMvc.perform(get("/api/tasks/upcoming")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].title").value("Upcoming Soon"))
                .andExpect(jsonPath("$.content[1].title").value("Upcoming Later"));

        // Overdue: incomplete tasks with dueAt < now
        mockMvc.perform(get("/api/tasks/overdue")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("Overdue Edit"));
    }

    @Test
    void validationAndReminderAfterDueDateReturnBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        // Missing required fields
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "taskType": null,
                                  "priority": null
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andExpect(jsonPath("$.message").value(containsString("taskType")))
                .andExpect(jsonPath("$.message").value(containsString("priority")));

        // reminderAt after dueAt
        Instant dueAt = Instant.parse("2026-12-10T10:00:00Z");
        Instant invalidReminder = Instant.parse("2026-12-10T12:00:00Z");
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Record Reel",
                                  "taskType": "RECORD",
                                  "priority": "HIGH",
                                  "dueAt": "%s",
                                  "reminderAt": "%s"
                                }
                                """.formatted(dueAt, invalidReminder)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("Reminder date must not occur after due date")));

        // Invalid enum value
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Record Reel",
                                  "taskType": "INVALID_TYPE",
                                  "priority": "HIGH"
                                }
                                """))
                .andExpect(status().isBadRequest());

        assertThat(productionTaskRepository.count()).isZero();
    }

    @Test
    void crossUserAccessAndForeignCalendarEntryReferenceReturnNotFound() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String tokenB = createToken(userB, "b@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

        CalendarEntry userACalendar = saveCalendarEntry(userA, "User A Schedule");
        ProductionTask userATask = saveTask(
                userA,
                "User A Private Task",
                TaskType.SCRIPT,
                TaskPriority.HIGH,
                TaskStatus.TODO,
                Instant.now().plus(1, ChronoUnit.DAYS)
        );

        mockMvc.perform(get("/api/tasks")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        mockMvc.perform(get("/api/tasks/{id}", userATask.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/tasks/{id}", userATask.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Hijacked",
                                  "taskType": "OTHER",
                                  "priority": "LOW"
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/tasks/{id}/status", userATask.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/tasks/{id}", userATask.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // User B cannot link User A's calendarEntryId
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Cross-user calendar link",
                                  "taskType": "PUBLISH",
                                  "priority": "MEDIUM",
                                  "calendarEntryId": "%s"
                                }
                                """.formatted(userACalendar.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Referenced calendar entry not found"));

        assertThat(productionTaskRepository.count()).isEqualTo(1);
    }

    @Test
    void missingAndInvalidJwtAreRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/tasks"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/tasks"));

        mockMvc.perform(get("/api/tasks/upcoming")
                        .header("Authorization", "Bearer malformed-token"))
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
        mockMvc.perform(get("/api/tasks/overdue")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void persistsAndReturnsUtcInstantsForOffsetRequestsUnderIstJvmTimezone() throws Exception {
        TimeZone originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        try {
            UUID userId = UUID.randomUUID();
            String token = createToken(userId, "creator@example.com", jwtIssuer, Instant.now().plusSeconds(900), testJwtEncoder);

            // +05:30 timestamps crossing UTC midnight (2026-12-10 01:00 IST == 2026-12-09 19:30 UTC)
            String payload = """
                    {
                      "title": "Timezone Round-Trip Task",
                      "taskType": "EDIT",
                      "priority": "MEDIUM",
                      "dueAt": "2026-12-10T01:00:00+05:30",
                      "reminderAt": "2026-12-10T00:15:00+05:30"
                    }
                    """;

            MvcResult result = mockMvc.perform(post("/api/tasks")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.dueAt").value("2026-12-09T19:30:00Z"))
                    .andExpect(jsonPath("$.reminderAt").value("2026-12-09T18:45:00Z"))
                    .andReturn();

            UUID taskId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asString());
            ProductionTask persisted = productionTaskRepository.findByIdAndUserId(taskId, userId).orElseThrow();
            assertThat(persisted.getDueAt()).isEqualTo(Instant.parse("2026-12-09T19:30:00Z"));
            assertThat(persisted.getReminderAt()).isEqualTo(Instant.parse("2026-12-09T18:45:00Z"));
        } finally {
            TimeZone.setDefault(originalZone);
        }
    }

    private CalendarEntry saveCalendarEntry(UUID userId, String title) {
        CalendarEntry entry = new CalendarEntry();
        entry.setUserId(userId);
        entry.setTitle(title);
        entry.setScheduledAt(Instant.now().plus(2, ChronoUnit.DAYS));
        entry.setStatus(CalendarStatus.PLANNED);
        return calendarEntryRepository.saveAndFlush(entry);
    }

    private ProductionTask saveTask(
            UUID userId,
            String title,
            TaskType taskType,
            TaskPriority priority,
            TaskStatus status,
            Instant dueAt
    ) {
        ProductionTask task = new ProductionTask();
        task.setUserId(userId);
        task.setTitle(title);
        task.setTaskType(taskType);
        task.setPriority(priority);
        task.setStatus(status);
        task.setDueAt(dueAt);
        return productionTaskRepository.saveAndFlush(task);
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
