package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.config.UserBrandServiceProperties;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.BrandBrainConfidence;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.BrandBrainReviewStatus;
import com.crewmate.aigen.dto.BrandBrainSource;
import com.crewmate.aigen.dto.PersistedBrandBrainDto;
import com.crewmate.aigen.dto.SaveBrandBrainSnapshotDto;
import com.crewmate.aigen.dto.SnapshotAnalyzedVideoDto;
import com.crewmate.aigen.dto.SnapshotAttributeDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class UserBrandClientTest {

    private static final String BASE_URL = "http://localhost:8081";
    private static final String INTERNAL_SECRET = "super-secret-internal-key-for-tests";
    private static final String FINGERPRINT = "a".repeat(64);
    private static final String VIDEO_HASH = "b".repeat(64);

    @Test
    void fetchesBrandBrainContextWithBearerJwtAndHandlesNullableMetadata(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UserBrandClient client = new UserBrandClient(
                builder,
                new UserBrandServiceProperties(BASE_URL, 2000, 5000, INTERNAL_SECRET)
        );

        UUID userId = UUID.randomUUID();
        UUID brandBrainId = UUID.randomUUID();
        String jwt = "header.payload.creator-context-jwt";

        server.expect(requestTo(BASE_URL + "/api/brand-brain/context"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andRespond(withSuccess("""
                        {
                          "userId": "%s",
                          "creatorProfile": null,
                          "hasBrandBrain": true,
                          "brandBrainId": "%s",
                          "linkedSocialAccountId": null,
                          "channelName": null,
                          "sourceFingerprint": null,
                          "analysisSummary": null,
                          "lastAnalyzedAt": null,
                          "activeAttributes": [
                            {
                              "id": "%s",
                              "attributeType": "PILLAR",
                              "label": "System Design",
                              "description": "Manual pillar",
                              "confidence": "HIGH",
                              "hypothesis": false,
                              "evidenceSummary": "Added manually by creator",
                              "source": "CREATOR_MANUAL_EDIT",
                              "reviewStatus": "ACCEPTED",
                              "sourceFingerprint": null,
                              "createdAt": "2026-12-10T10:00:00Z",
                              "updatedAt": "2026-12-10T10:00:00Z"
                            }
                          ],
                          "excludedAttributes": [],
                          "analyzedVideoIds": []
                        }
                        """.formatted(userId, brandBrainId, UUID.randomUUID()), MediaType.APPLICATION_JSON));

        BrandBrainContextDto context = client.fetchBrandBrainContext(jwt);

        assertThat(context.userId()).isEqualTo(userId);
        assertThat(context.creatorProfile()).isNull();
        assertThat(context.hasBrandBrain()).isTrue();
        assertThat(context.sourceFingerprint()).isNull();
        assertThat(context.analysisSummary()).isNull();
        assertThat(context.lastAnalyzedAt()).isNull();
        assertThat(context.activeAttributes()).hasSize(1);
        assertThat(context.activeAttributes().getFirst().attributeType()).isEqualTo(BrandBrainAttributeType.PILLAR);
        assertThat(context.excludedAttributes()).isEmpty();
        assertThat(context.analyzedVideoIds()).isEmpty();
        assertThat(logs.getOut()).doesNotContain(jwt);
        server.verify();
    }

    @Test
    void savesSnapshotWithMandatoryInternalHeadersAndMatchingDelegatedUserId(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UserBrandClient client = new UserBrandClient(
                builder,
                new UserBrandServiceProperties(BASE_URL, 2000, 5000, INTERNAL_SECRET)
        );

        UUID userId = UUID.randomUUID();
        UUID socialAccountId = UUID.randomUUID();
        UUID brandBrainId = UUID.randomUUID();
        Instant analyzedAt = Instant.parse("2026-12-15T10:00:00Z");

        SaveBrandBrainSnapshotDto request = new SaveBrandBrainSnapshotDto(
                socialAccountId,
                "Just Being Gaurav",
                FINGERPRINT,
                "Multi-topic engineering and creator lifestyle channel.",
                analyzedAt,
                List.of(new SnapshotAttributeDto(
                        BrandBrainAttributeType.RECURRING_THEME,
                        "Java Backend Interviews",
                        "Observed across recent uploads",
                        BrandBrainConfidence.HIGH,
                        false,
                        "Found in 3 recent videos",
                        BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS
                )),
                List.of(new SnapshotAnalyzedVideoDto(
                        "vid-1",
                        "Spring Security Tips",
                        analyzedAt.minusSeconds(3600),
                        VIDEO_HASH,
                        analyzedAt
                ))
        );

        server.expect(requestTo(BASE_URL + "/api/internal/brand-brain/users/" + userId + "/snapshot"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("X-Internal-Secret", INTERNAL_SECRET))
                .andExpect(header("X-Delegated-User-Id", userId.toString()))
                .andExpect(jsonPath("$.sourceFingerprint").value(FINGERPRINT))
                .andExpect(jsonPath("$.attributes[0].attributeType").value("RECURRING_THEME"))
                .andExpect(jsonPath("$.analyzedVideos[0].externalVideoId").value("vid-1"))
                .andRespond(withSuccess("""
                        {
                          "exists": true,
                          "id": "%s",
                          "userId": "%s",
                          "linkedSocialAccountId": "%s",
                          "channelName": "Just Being Gaurav",
                          "sourceFingerprint": "%s",
                          "analysisSummary": "Multi-topic engineering and creator lifestyle channel.",
                          "lastAnalyzedAt": "2026-12-15T10:00:00Z",
                          "createdAt": "2026-12-15T10:00:00Z",
                          "updatedAt": "2026-12-15T10:00:00Z",
                          "pendingAttributes": [
                            {
                              "id": "%s",
                              "attributeType": "RECURRING_THEME",
                              "label": "Java Backend Interviews",
                              "description": "Observed across recent uploads",
                              "confidence": "HIGH",
                              "hypothesis": false,
                              "evidenceSummary": "Found in 3 recent videos",
                              "source": "YOUTUBE_CONTENT_ANALYSIS",
                              "reviewStatus": "PENDING_REVIEW",
                              "sourceFingerprint": "%s",
                              "createdAt": "2026-12-15T10:00:00Z",
                              "updatedAt": "2026-12-15T10:00:00Z"
                            }
                          ],
                          "activeAttributes": [],
                          "rejectedAttributes": [],
                          "analyzedVideos": [
                            {
                              "id": "%s",
                              "externalVideoId": "vid-1",
                              "videoTitle": "Spring Security Tips",
                              "publishedAt": "2026-12-15T09:00:00Z",
                              "contentHash": "%s",
                              "analyzedAt": "2026-12-15T10:00:00Z"
                            }
                          ]
                        }
                        """.formatted(
                        brandBrainId, userId, socialAccountId, FINGERPRINT,
                        UUID.randomUUID(), FINGERPRINT, UUID.randomUUID(), VIDEO_HASH
                ), MediaType.APPLICATION_JSON));

        PersistedBrandBrainDto saved = client.saveAnalyzedSnapshot(userId, request);

        assertThat(saved.exists()).isTrue();
        assertThat(saved.id()).isEqualTo(brandBrainId);
        assertThat(saved.userId()).isEqualTo(userId);
        assertThat(saved.channelName()).isEqualTo("Just Being Gaurav");
        assertThat(saved.pendingAttributes()).hasSize(1);
        assertThat(saved.pendingAttributes().getFirst().reviewStatus()).isEqualTo(BrandBrainReviewStatus.PENDING_REVIEW);
        assertThat(saved.analyzedVideos()).hasSize(1);
        assertThat(logs.getOut()).doesNotContain(INTERNAL_SECRET);
        server.verify();
    }

    @Test
    void missingOrBlankInternalSecretFailsClosedBeforeMakingHttpCall(CapturedOutput logs) {
        UUID userId = UUID.randomUUID();
        SaveBrandBrainSnapshotDto request = sampleSnapshotRequest();

        for (String badSecret : new String[]{null, "", "   "}) {
            RestClient.Builder builder = RestClient.builder();
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            UserBrandClient client = new UserBrandClient(
                    builder,
                    new UserBrandServiceProperties(BASE_URL, 2000, 5000, badSecret)
            );

            assertThatThrownBy(() -> client.saveAnalyzedSnapshot(userId, request))
                    .isInstanceOf(AiGenerationException.class)
                    .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus())
                            .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR))
                    .hasMessageNotContaining("INTERNAL_SERVICE_SECRET");
            server.verify();
        }
        assertThat(logs.getOut()).doesNotContain(INTERNAL_SECRET);
    }

    @Test
    void sanitizesHttpAndTimeoutErrorsWithoutExposingSecretsOrRawBodies(CapturedOutput logs) {
        UUID userId = UUID.randomUUID();
        String jwt = "header.payload.context-error-jwt";
        SaveBrandBrainSnapshotDto request = sampleSnapshotRequest();

        assertSnapshotHttpError(userId, request, HttpStatus.BAD_REQUEST, HttpStatus.BAD_REQUEST);
        assertSnapshotHttpError(userId, request, HttpStatus.UNAUTHORIZED, HttpStatus.UNAUTHORIZED);
        assertSnapshotHttpError(userId, request, HttpStatus.FORBIDDEN, HttpStatus.FORBIDDEN);
        assertSnapshotHttpError(userId, request, HttpStatus.CONFLICT, HttpStatus.CONFLICT);
        assertSnapshotHttpError(userId, request, HttpStatus.TOO_MANY_REQUESTS, HttpStatus.SERVICE_UNAVAILABLE);
        assertSnapshotHttpError(userId, request, HttpStatus.BAD_GATEWAY, HttpStatus.BAD_GATEWAY);
        assertSnapshotHttpError(userId, request, HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE);

        // 404 maps to ResourceNotFoundException
        RestClient.Builder notFoundBuilder = RestClient.builder();
        MockRestServiceServer notFoundServer = MockRestServiceServer.bindTo(notFoundBuilder).build();
        UserBrandClient notFoundClient = new UserBrandClient(
                notFoundBuilder, new UserBrandServiceProperties(BASE_URL, 2000, 5000, INTERNAL_SECRET)
        );
        notFoundServer.expect(requestTo(BASE_URL + "/api/brand-brain/context"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body("{\"secret\":\"raw-404\"}"));
        assertThatThrownBy(() -> notFoundClient.fetchBrandBrainContext(jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageNotContaining("raw-404")
                .hasMessageNotContaining(jwt);
        notFoundServer.verify();

        // Connection timeout & read timeout -> 503
        for (Exception ioEx : List.of(new ConnectException("connect timed out"), new SocketTimeoutException("read timed out"))) {
            RestClient.Builder timeoutBuilder = RestClient.builder();
            MockRestServiceServer timeoutServer = MockRestServiceServer.bindTo(timeoutBuilder).build();
            UserBrandClient timeoutClient = new UserBrandClient(
                    timeoutBuilder, new UserBrandServiceProperties(BASE_URL, 2000, 5000, INTERNAL_SECRET)
            );
            timeoutServer.expect(requestTo(BASE_URL + "/api/internal/brand-brain/users/" + userId + "/snapshot"))
                    .andRespond(req -> {
                        throw new ResourceAccessException("I/O error", (java.io.IOException) ioEx);
                    });
            assertThatThrownBy(() -> timeoutClient.saveAnalyzedSnapshot(userId, request))
                    .isInstanceOf(AiGenerationException.class)
                    .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                    .hasMessageNotContaining(INTERNAL_SECRET);
            timeoutServer.verify();
        }

        assertThat(logs.getOut()).doesNotContain(INTERNAL_SECRET);
        assertThat(logs.getOut()).doesNotContain(jwt);
    }

    @Test
    void applicationPropertiesConfigureDefaultsWithoutHardcodedSecret() throws Exception {
        Properties mainProps = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        assertThat(mainProps.getProperty("crewmate.user-brand-service.base-url"))
                .isEqualTo("${USER_BRAND_SERVICE_BASE_URL:http://localhost:8081}");
        assertThat(mainProps.getProperty("crewmate.user-brand-service.connect-timeout-ms"))
                .isEqualTo("${USER_BRAND_SERVICE_CONNECT_TIMEOUT_MS:2000}");
        assertThat(mainProps.getProperty("crewmate.user-brand-service.read-timeout-ms"))
                .isEqualTo("${USER_BRAND_SERVICE_READ_TIMEOUT_MS:5000}");
        assertThat(mainProps.getProperty("crewmate.user-brand-service.internal-secret"))
                .isEqualTo("${INTERNAL_SERVICE_SECRET:}");
    }

    @Test
    void fetchesFullBrandBrainWithPendingActiveRejectedAttributesAndNormalizesNullCollections(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UserBrandClient client = new UserBrandClient(
                builder,
                new UserBrandServiceProperties(BASE_URL, 2000, 5000, INTERNAL_SECRET)
        );

        UUID userId = UUID.randomUUID();
        UUID brandBrainId = UUID.randomUUID();
        String jwt = "header.payload.full-brain-jwt";

        server.expect(requestTo(BASE_URL + "/api/brand-brain"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andRespond(withSuccess("""
                        {
                          "exists": true,
                          "id": "%s",
                          "userId": "%s",
                          "linkedSocialAccountId": "%s",
                          "channelName": "Just Being Gaurav",
                          "sourceFingerprint": "%s",
                          "analysisSummary": "Multi-topic channel",
                          "lastAnalyzedAt": "2026-12-15T10:00:00Z",
                          "createdAt": "2026-12-10T10:00:00Z",
                          "updatedAt": "2026-12-15T10:00:00Z",
                          "pendingAttributes": [
                            {
                              "id": "%s",
                              "attributeType": "RECURRING_THEME",
                              "label": "Spring Boot",
                              "description": "Backend tutorials",
                              "confidence": "HIGH",
                              "hypothesis": false,
                              "evidenceSummary": "Observed in 3 videos",
                              "source": "YOUTUBE_CONTENT_ANALYSIS",
                              "reviewStatus": "PENDING_REVIEW",
                              "sourceFingerprint": "%s"
                            }
                          ],
                          "activeAttributes": [
                            {
                              "id": "%s",
                              "attributeType": "PILLAR",
                              "label": "Engineering",
                              "description": "Core pillar",
                              "confidence": "HIGH",
                              "hypothesis": false,
                              "evidenceSummary": "Manual",
                              "source": "CREATOR_MANUAL_EDIT",
                              "reviewStatus": "ACCEPTED"
                            }
                          ],
                          "rejectedAttributes": [
                            {
                              "id": "%s",
                              "attributeType": "CONTENT_GAP",
                              "label": "Clickbait",
                              "description": "Rejected",
                              "confidence": "LOW",
                              "hypothesis": false,
                              "evidenceSummary": "Rejected",
                              "source": "YOUTUBE_CONTENT_ANALYSIS",
                              "reviewStatus": "REJECTED"
                            }
                          ],
                          "analyzedVideos": null
                        }
                        """.formatted(
                        brandBrainId, userId, UUID.randomUUID(), FINGERPRINT,
                        UUID.randomUUID(), FINGERPRINT, UUID.randomUUID(), UUID.randomUUID()
                ), MediaType.APPLICATION_JSON));

        PersistedBrandBrainDto brain = client.fetchBrandBrain(jwt);

        assertThat(brain.exists()).isTrue();
        assertThat(brain.id()).isEqualTo(brandBrainId);
        assertThat(brain.pendingAttributes()).hasSize(1);
        assertThat(brain.activeAttributes()).hasSize(1);
        assertThat(brain.rejectedAttributes()).hasSize(1);
        assertThat(brain.analyzedVideos()).isEmpty();

        // Empty response body -> 502; 401/503 -> mapped cleanly without leaking body/JWT
        server.reset();
        server.expect(requestTo(BASE_URL + "/api/brand-brain"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.fetchBrandBrain(jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        server.reset();
        server.expect(requestTo(BASE_URL + "/api/brand-brain"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"secret\":\"raw-401\"}"));
        assertThatThrownBy(() -> client.fetchBrandBrain(jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessageNotContaining("raw-401")
                .hasMessageNotContaining(jwt);

        server.reset();
        server.expect(requestTo(BASE_URL + "/api/brand-brain"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("{\"secret\":\"raw-503\"}"));
        assertThatThrownBy(() -> client.fetchBrandBrain(jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                .hasMessageNotContaining("raw-503")
                .hasMessageNotContaining(jwt);

        assertThatThrownBy(() -> client.fetchBrandBrain("   "))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        assertThat(logs.getOut()).doesNotContain(jwt);
        assertThat(logs.getOut()).doesNotContain(INTERNAL_SECRET);
        server.verify();
    }

    private void assertSnapshotHttpError(
            UUID userId,
            SaveBrandBrainSnapshotDto request,
            HttpStatus upstreamStatus,
            HttpStatus expectedStatus
    ) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UserBrandClient client = new UserBrandClient(
                builder, new UserBrandServiceProperties(BASE_URL, 2000, 5000, INTERNAL_SECRET)
        );
        server.expect(requestTo(BASE_URL + "/api/internal/brand-brain/users/" + userId + "/snapshot"))
                .andRespond(withStatus(upstreamStatus).contentType(MediaType.APPLICATION_JSON).body("{\"raw\":\"sensitive-body\"}"));
        assertThatThrownBy(() -> client.saveAnalyzedSnapshot(userId, request))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(expectedStatus))
                .hasMessageNotContaining("sensitive-body")
                .hasMessageNotContaining(INTERNAL_SECRET);
        server.verify();
    }

    private SaveBrandBrainSnapshotDto sampleSnapshotRequest() {
        Instant now = Instant.parse("2026-12-15T10:00:00Z");
        return new SaveBrandBrainSnapshotDto(
                UUID.randomUUID(),
                "Channel",
                FINGERPRINT,
                "Summary",
                now,
                List.of(),
                List.of()
        );
    }
}
