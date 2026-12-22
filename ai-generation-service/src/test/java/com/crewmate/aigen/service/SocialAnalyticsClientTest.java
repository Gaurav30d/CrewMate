package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidAnalyticsRequestException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.config.SocialServiceProperties;
import com.crewmate.aigen.dto.MonthlyChannelAnalyticsComparisonDto;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;
import com.crewmate.aigen.dto.SocialAccountDto;
import com.crewmate.aigen.dto.YouTubeChannelAnalyticsDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.SocketTimeoutException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class SocialAnalyticsClientTest {

    private static final String BASE_URL = "http://localhost:8085";

    @Test
    void fetchesChannelAnalyticsAndPreviousMonthComparisonWithExactQueryParamsAndBearerJwt(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder,
                new SocialServiceProperties(BASE_URL, 1000, 5000)
        );

        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.creator-secret-jwt";
        MonthlyComparisonWindow window = new MonthlyComparisonWindow(
                YearMonth.of(2026, 12),
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 11),
                11,
                YearMonth.of(2026, 11),
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 11),
                11,
                true
        );

        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/channel?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(req -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(req.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(params.getFirst("startDate")).isEqualTo("2026-12-01");
                    assertThat(params.getFirst("endDate")).isEqualTo("2026-12-11");
                })
                .andRespond(withSuccess("""
                        {
                          "accountId": "%s",
                          "channelId": "UC_GAURAV",
                          "channelName": "Just Being Gaurav",
                          "startDate": "2026-12-01",
                          "endDate": "2026-12-11",
                          "summary": {
                            "views": 18500,
                            "estimatedMinutesWatched": 29400,
                            "averageViewDurationSeconds": 95,
                            "likes": 1240,
                            "comments": 88,
                            "shares": 42,
                            "subscribersGained": 170,
                            "subscribersLost": -3
                          },
                          "dailyMetrics": [
                            {
                              "date": "2026-12-01",
                              "views": 1500,
                              "estimatedMinutesWatched": 2400,
                              "averageViewDurationSeconds": 96,
                              "likes": 102,
                              "comments": 7,
                              "shares": 3,
                              "subscribersGained": 14,
                              "subscribersLost": 1
                            }
                          ]
                        }
                        """.formatted(accountId), MediaType.APPLICATION_JSON));

        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/channel?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(req -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(req.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(params.getFirst("startDate")).isEqualTo("2026-11-01");
                    assertThat(params.getFirst("endDate")).isEqualTo("2026-11-11");
                })
                .andRespond(withSuccess("""
                        {
                          "accountId": "%s",
                          "channelId": "UC_GAURAV",
                          "channelName": "Just Being Gaurav",
                          "startDate": "2026-11-01",
                          "endDate": "2026-11-11",
                          "summary": {
                            "views": 12000,
                            "estimatedMinutesWatched": 19500,
                            "averageViewDurationSeconds": 92,
                            "likes": 820,
                            "comments": 55,
                            "shares": 21,
                            "subscribersGained": 110,
                            "subscribersLost": 9
                          },
                          "dailyMetrics": null
                        }
                        """.formatted(accountId), MediaType.APPLICATION_JSON));

        MonthlyChannelAnalyticsComparisonDto comparison =
                client.fetchChannelAnalyticsComparison(accountId, window, jwt);

        YouTubeChannelAnalyticsDto current = comparison.currentPeriod();
        assertThat(current.accountId()).isEqualTo(accountId);
        assertThat(current.channelId()).isEqualTo("UC_GAURAV");
        assertThat(current.startDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(current.endDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(current.summary().views()).isEqualTo(18500L);
        assertThat(current.summary().subscribersLost()).isEqualTo(-3L);
        assertThat(current.dailyMetrics()).hasSize(1);

        assertThat(comparison.previousPeriod().startDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(comparison.previousPeriod().endDate()).isEqualTo(LocalDate.of(2026, 11, 11));
        assertThat(comparison.previousPeriod().summary().views()).isEqualTo(12000L);
        assertThat(comparison.previousPeriod().dailyMetrics()).isEmpty();

        server.verify();
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(jwt);
    }

    @Test
    void fetchesVideoAnalyticsAndHandlesEmptyAndNullItemsSafely(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder,
                new SocialServiceProperties(BASE_URL, 1000, 5000)
        );

        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.video-secret-jwt";
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 11);

        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(req -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(req.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(params.getFirst("startDate")).isEqualTo("2026-12-01");
                    assertThat(params.getFirst("endDate")).isEqualTo("2026-12-11");
                    assertThat(params.getFirst("size")).isEqualTo("10");
                })
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {
                              "videoId": "vid_1",
                              "title": "Top Short",
                              "description": "Short description",
                              "thumbnailUrl": "https://img/vid_1.jpg",
                              "publishedAt": "2026-12-03T10:00:00Z",
                              "durationSeconds": 45,
                              "privacyStatus": "public",
                              "analytics": {
                                "views": 4200,
                                "estimatedMinutesWatched": 3100,
                                "averageViewDurationSeconds": 44,
                                "likes": 320,
                                "comments": 19,
                                "shares": 14,
                                "subscribersGained": 38,
                                "subscribersLost": -1
                              }
                            }
                          ],
                          "nextPageToken": "NEXT_1",
                          "prevPageToken": null,
                          "totalResults": 14,
                          "startDate": "2026-12-01",
                          "endDate": "2026-12-11"
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeVideoAnalyticsPageDto page = client.fetchVideoAnalytics(accountId, start, end, null, jwt);
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).videoId()).isEqualTo("vid_1");
        assertThat(page.items().get(0).publishedAt()).isEqualTo(Instant.parse("2026-12-03T10:00:00Z"));
        assertThat(page.items().get(0).analytics().subscribersLost()).isEqualTo(-1L);
        assertThat(page.nextPageToken()).isEqualTo("NEXT_1");
        assertThat(page.totalResults()).isEqualTo(14);
        server.verify();

        // Empty video items list succeeds cleanly
        server.reset();
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andExpect(req -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(req.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(params.getFirst("size")).isEqualTo("5");
                })
                .andRespond(withSuccess("""
                        {
                          "items": [],
                          "nextPageToken": null,
                          "prevPageToken": null,
                          "totalResults": 0,
                          "startDate": "2026-12-01",
                          "endDate": "2026-12-11"
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeVideoAnalyticsPageDto emptyPage = client.fetchVideoAnalytics(accountId, start, end, 5, jwt);
        assertThat(emptyPage.items()).isEmpty();
        assertThat(emptyPage.totalResults()).isZero();
        server.verify();

        // Null items normalized cleanly to empty list and null elements filtered
        server.reset();
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andRespond(withSuccess("""
                        {
                          "items": [null],
                          "totalResults": 0,
                          "startDate": "2026-12-01",
                          "endDate": "2026-12-11"
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeVideoAnalyticsPageDto nullItemsPage = client.fetchVideoAnalytics(accountId, start, end, 10, jwt);
        assertThat(nullItemsPage.items()).isEmpty();
        server.verify();

        server.reset();
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andRespond(withSuccess("""
                        {
                          "items": null,
                          "totalResults": 0,
                          "startDate": "2026-12-01",
                          "endDate": "2026-12-11"
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeVideoAnalyticsPageDto absentItemsPage = client.fetchVideoAnalytics(accountId, start, end, 10, jwt);
        assertThat(absentItemsPage.items()).isEmpty();
        server.verify();

        assertThat(logs.getOut() + logs.getErr()).doesNotContain(jwt);
    }

    @Test
    void mapsAllUpstreamErrorsTimeoutsAndNullPayloadsWithoutLeakingSensitiveData(CapturedOutput logs) {
        UUID accountId = UUID.randomUUID();
        String sensitiveJwt = "secret-forwarded-jwt-value";
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 11);

        // Channel endpoint status mappings
        assertChannel404(accountId, start, end, sensitiveJwt, "raw-foreign-account-leak " + sensitiveJwt);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.BAD_REQUEST, "raw-400-leak", HttpStatus.BAD_REQUEST);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.UNAUTHORIZED, "raw-401-leak", HttpStatus.UNAUTHORIZED);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.FORBIDDEN, "raw-403-leak", HttpStatus.FORBIDDEN);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.CONFLICT, "raw-409-leak", HttpStatus.CONFLICT);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.TOO_MANY_REQUESTS, "raw-429-leak", HttpStatus.SERVICE_UNAVAILABLE);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.SERVICE_UNAVAILABLE, "raw-503-leak", HttpStatus.SERVICE_UNAVAILABLE);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.BAD_GATEWAY, "raw-502-leak", HttpStatus.BAD_GATEWAY);
        assertChannelStatus(accountId, start, end, sensitiveJwt, HttpStatus.INTERNAL_SERVER_ERROR, "raw-500-stack-trace", HttpStatus.BAD_GATEWAY);

        // Null channel response, null summary, missing metric values, and null daily fields -> sanitized 502
        assertChannelNullPayload(accountId, start, end, sensitiveJwt, "");
        assertChannelNullPayload(accountId, start, end, sensitiveJwt, "{\"summary\":null}");
        assertChannelNullPayload(accountId, start, end, sensitiveJwt, "{\"summary\":{\"views\":100}}");
        assertChannelNullPayload(accountId, start, end, sensitiveJwt, """
                {
                  "summary": {
                    "views": null,
                    "estimatedMinutesWatched": 0,
                    "averageViewDurationSeconds": 0,
                    "likes": 0,
                    "comments": 0,
                    "shares": 0,
                    "subscribersGained": 0,
                    "subscribersLost": 0
                  }
                }
                """);
        assertChannelNullPayload(accountId, start, end, sensitiveJwt, """
                {
                  "summary": {
                    "views": 0,
                    "estimatedMinutesWatched": 0,
                    "averageViewDurationSeconds": 0,
                    "likes": 0,
                    "comments": 0,
                    "shares": 0,
                    "subscribersGained": 0,
                    "subscribersLost": 0
                  },
                  "dailyMetrics": [
                    { "date": "2026-12-01" }
                  ]
                }
                """);

        // Video endpoint error mappings & null payload
        assertVideo404(accountId, start, end, sensitiveJwt);
        assertVideoStatus(accountId, start, end, sensitiveJwt, HttpStatus.FORBIDDEN, "raw-video-403-leak", HttpStatus.FORBIDDEN);
        assertVideoStatus(accountId, start, end, sensitiveJwt, HttpStatus.TOO_MANY_REQUESTS, "raw-video-429-leak", HttpStatus.SERVICE_UNAVAILABLE);
        assertVideoStatus(accountId, start, end, sensitiveJwt, HttpStatus.BAD_GATEWAY, "raw-video-502-leak", HttpStatus.BAD_GATEWAY);
        assertVideoNullPayload(accountId, start, end, sensitiveJwt);

        // Timeout on channel & video endpoints -> 503
        RestClient.Builder timeoutBuilder = RestClient.builder();
        MockRestServiceServer timeoutServer = MockRestServiceServer.bindTo(timeoutBuilder).build();
        SocialAnalyticsClient timeoutClient = new SocialAnalyticsClient(
                timeoutBuilder,
                new SocialServiceProperties(BASE_URL, 1000, 1000)
        );
        timeoutServer.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/channel?")))
                .andRespond(req -> {
                    throw new ResourceAccessException("I/O error", new SocketTimeoutException("Read timed out"));
                });
        assertThatThrownBy(() -> timeoutClient.fetchChannelAnalytics(accountId, start, end, sensitiveJwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                .hasMessageNotContaining("Read timed out")
                .hasMessageNotContaining(sensitiveJwt)
                .hasMessageNotContaining(BASE_URL);
        timeoutServer.verify();

        timeoutServer.reset();
        timeoutServer.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andRespond(req -> {
                    throw new ResourceAccessException("I/O error", new SocketTimeoutException("Video read timed out"));
                });
        assertThatThrownBy(() -> timeoutClient.fetchVideoAnalytics(accountId, start, end, 10, sensitiveJwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                .hasMessageNotContaining("Video read timed out")
                .hasMessageNotContaining(sensitiveJwt);
        timeoutServer.verify();

        assertThat(logs.getOut() + logs.getErr()).doesNotContain(
                sensitiveJwt,
                "raw-foreign-account-leak",
                "raw-400-leak",
                "raw-401-leak",
                "raw-403-leak",
                "raw-409-leak",
                "raw-429-leak",
                "raw-503-leak",
                "raw-502-leak",
                "raw-500-stack-trace",
                "raw-video-403-leak",
                "raw-video-429-leak",
                "raw-video-502-leak"
        );
    }

    @Test
    void validatesInputsAndComparisonWindowsBeforeMakingAnyHttpRequest() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder,
                new SocialServiceProperties(BASE_URL, 1000, 5000)
        );

        UUID accountId = UUID.randomUUID();
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 11);

        assertThatThrownBy(() -> client.fetchChannelAnalytics(null, start, end, "jwt"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> client.fetchChannelAnalytics(accountId, start, end, "  "))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.fetchChannelAnalytics(accountId, null, end, "jwt"))
                .isInstanceOf(InvalidAnalyticsRequestException.class);
        assertThatThrownBy(() -> client.fetchChannelAnalytics(accountId, end, start, "jwt"))
                .isInstanceOf(InvalidAnalyticsRequestException.class);
        assertThatThrownBy(() -> client.fetchChannelAnalytics(
                accountId, LocalDate.of(2025, 12, 11), LocalDate.of(2026, 12, 11), "jwt"
        )).isInstanceOf(InvalidAnalyticsRequestException.class);

        assertThatThrownBy(() -> client.fetchVideoAnalytics(accountId, start, end, 0, "jwt"))
                .isInstanceOf(InvalidAnalyticsRequestException.class);
        assertThatThrownBy(() -> client.fetchVideoAnalytics(accountId, start, end, 11, "jwt"))
                .isInstanceOf(InvalidAnalyticsRequestException.class);

        assertThatThrownBy(() -> client.fetchChannelAnalyticsComparison(accountId, null, "jwt"))
                .isInstanceOf(NullPointerException.class);

        // Invalid previous comparison window must fail BEFORE the first HTTP request is issued
        MonthlyComparisonWindow invalidPreviousWindow = new MonthlyComparisonWindow(
                YearMonth.of(2026, 12),
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 11),
                11,
                YearMonth.of(2026, 11),
                LocalDate.of(2026, 11, 20),
                LocalDate.of(2026, 11, 10),
                0,
                true
        );
        assertThatThrownBy(() -> client.fetchChannelAnalyticsComparison(accountId, invalidPreviousWindow, "jwt"))
                .isInstanceOf(InvalidAnalyticsRequestException.class)
                .hasMessageContaining("startDate");

        // Oversized previous window (>365 days) also fails before first HTTP request
        MonthlyComparisonWindow oversizedPreviousWindow = new MonthlyComparisonWindow(
                YearMonth.of(2026, 12),
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 11),
                11,
                YearMonth.of(2025, 12),
                LocalDate.of(2025, 11, 1),
                LocalDate.of(2026, 11, 1),
                366,
                false
        );
        assertThatThrownBy(() -> client.fetchChannelAnalyticsComparison(accountId, oversizedPreviousWindow, "jwt"))
                .isInstanceOf(InvalidAnalyticsRequestException.class)
                .hasMessageContaining("365");

        server.verify();
    }

    private void assertChannel404(UUID accountId, LocalDate start, LocalDate end, String jwt, String rawBody) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/channel?")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON).body(rawBody));
        assertThatThrownBy(() -> client.fetchChannelAnalytics(accountId, start, end, jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Connected social account was not found")
                .hasMessageNotContaining(rawBody)
                .hasMessageNotContaining(jwt);
        server.verify();
    }

    private void assertChannelStatus(
            UUID accountId, LocalDate start, LocalDate end, String jwt,
            HttpStatus upstreamStatus, String rawBody, HttpStatus expectedStatus
    ) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/channel?")))
                .andRespond(withStatus(upstreamStatus).contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"" + rawBody + "\"}"));
        assertThatThrownBy(() -> client.fetchChannelAnalytics(accountId, start, end, jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(expectedStatus))
                .hasMessageNotContaining(rawBody)
                .hasMessageNotContaining(jwt)
                .hasMessageNotContaining(BASE_URL);
        server.verify();
    }

    private void assertChannelNullPayload(UUID accountId, LocalDate start, LocalDate end, String jwt, String jsonBody) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/channel?")))
                .andRespond(withSuccess(jsonBody, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.fetchChannelAnalytics(accountId, start, end, jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        server.verify();
    }

    private void assertVideo404(UUID accountId, LocalDate start, LocalDate end, String jwt) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"raw-404\"}"));
        assertThatThrownBy(() -> client.fetchVideoAnalytics(accountId, start, end, 10, jwt))
                .isInstanceOf(ResourceNotFoundException.class);
        server.verify();
    }

    private void assertVideoStatus(
            UUID accountId, LocalDate start, LocalDate end, String jwt,
            HttpStatus upstreamStatus, String rawBody, HttpStatus expectedStatus
    ) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andRespond(withStatus(upstreamStatus).contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"" + rawBody + "\"}"));
        assertThatThrownBy(() -> client.fetchVideoAnalytics(accountId, start, end, 10, jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(expectedStatus))
                .hasMessageNotContaining(rawBody)
                .hasMessageNotContaining(jwt);
        server.verify();
    }

    private void assertVideoNullPayload(UUID accountId, LocalDate start, LocalDate end, String jwt) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.fetchVideoAnalytics(accountId, start, end, 10, jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        server.verify();
    }

    @Test
    void fetchesConnectedAccountWithExactPathAndBearerJwt(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder,
                new SocialServiceProperties(BASE_URL, 1000, 5000)
        );

        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.account-jwt";

        server.expect(requestTo(BASE_URL + "/api/integrations/accounts/" + accountId))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andRespond(withSuccess("""
                        {
                          "accountId": "%s",
                          "platform": "YOUTUBE",
                          "externalAccountId": "UCNUgKxna_dfRFRh4E0nse_Q",
                          "externalAccountName": "Just Being Gaurav",
                          "externalAccountUrl": "https://www.youtube.com/channel/UCNUgKxna_dfRFRh4E0nse_Q",
                          "connectionStatus": "ACTIVE",
                          "grantedScopes": [
                            "https://www.googleapis.com/auth/youtube.readonly",
                            "https://www.googleapis.com/auth/yt-analytics.readonly"
                          ],
                          "tokenExpiresAt": "2026-12-15T19:00:00Z",
                          "createdAt": "2026-12-01T10:00:00Z",
                          "updatedAt": "2026-12-15T18:00:00Z"
                        }
                        """.formatted(accountId), MediaType.APPLICATION_JSON));

        SocialAccountDto account = client.fetchAccount(accountId, jwt);

        assertThat(account.accountId()).isEqualTo(accountId);
        assertThat(account.platform()).isEqualTo("YOUTUBE");
        assertThat(account.externalAccountId()).isEqualTo("UCNUgKxna_dfRFRh4E0nse_Q");
        assertThat(account.externalAccountName()).isEqualTo("Just Being Gaurav");
        assertThat(account.connectionStatus()).isEqualTo("ACTIVE");
        assertThat(account.grantedScopes()).containsExactly(
                "https://www.googleapis.com/auth/youtube.readonly",
                "https://www.googleapis.com/auth/yt-analytics.readonly"
        );
        assertThat(logs.getOut()).doesNotContain(jwt);
        server.verify();
    }

    @Test
    void fetchesPaginatedVideosWithUrlEncodedPageTokenAndDateSizeParams(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder,
                new SocialServiceProperties(BASE_URL, 1000, 5000)
        );

        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.videos-page-jwt";
        String rawPageToken = "CAMQ+Ao/=";
        LocalDate start = LocalDate.of(2026, 11, 15);
        LocalDate end = LocalDate.of(2026, 12, 12);

        server.expect(requestTo(startsWith(BASE_URL + "/api/integrations/accounts/" + accountId + "/analytics/videos?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(req -> {
                    String rawQuery = req.getURI().getRawQuery();
                    assertThat(rawQuery).contains("pageToken=CAMQ%2BAo%2F%3D");
                    assertThat(rawQuery).contains("size=10");
                    assertThat(rawQuery).contains("startDate=2026-11-15");
                    assertThat(rawQuery).contains("endDate=2026-12-12");
                })
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {
                              "videoId": "vid-page-2",
                              "title": "System Design Walkthrough",
                              "description": "Architecture breakdown",
                              "thumbnailUrl": "https://img.example/vid2.jpg",
                              "publishedAt": "2026-12-10T10:00:00Z",
                              "durationSeconds": 420,
                              "privacyStatus": "public",
                              "analytics": {
                                "views": 320,
                                "estimatedMinutesWatched": 910,
                                "averageViewDurationSeconds": 170,
                                "likes": 24,
                                "comments": 5,
                                "shares": 2,
                                "subscribersGained": 6,
                                "subscribersLost": 0
                              }
                            }
                          ],
                          "nextPageToken": "NEXT_TOKEN",
                          "prevPageToken": "PREV_TOKEN",
                          "totalResults": 18,
                          "startDate": "2026-11-15",
                          "endDate": "2026-12-12"
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeVideoAnalyticsPageDto page =
                client.fetchVideoAnalytics(accountId, start, end, rawPageToken, 10, jwt);

        assertThat(page.items()).hasSize(1);
        assertThat(page.items().getFirst().videoId()).isEqualTo("vid-page-2");
        assertThat(page.nextPageToken()).isEqualTo("NEXT_TOKEN");
        assertThat(page.prevPageToken()).isEqualTo("PREV_TOKEN");
        assertThat(page.totalResults()).isEqualTo(18);
        assertThat(logs.getOut()).doesNotContain(jwt);
        server.verify();
    }

    @Test
    void mapsAccountLookupErrorsSafelyWithoutLeakingBodiesOrJwt(CapturedOutput logs) {
        UUID accountId = UUID.randomUUID();
        String jwt = "header.payload.account-error-jwt";

        assertAccountError(accountId, jwt, HttpStatus.NOT_FOUND, ResourceNotFoundException.class, HttpStatus.NOT_FOUND);
        assertAccountStatus(accountId, jwt, HttpStatus.BAD_REQUEST, HttpStatus.BAD_REQUEST);
        assertAccountStatus(accountId, jwt, HttpStatus.UNAUTHORIZED, HttpStatus.UNAUTHORIZED);
        assertAccountStatus(accountId, jwt, HttpStatus.FORBIDDEN, HttpStatus.FORBIDDEN);
        assertAccountStatus(accountId, jwt, HttpStatus.CONFLICT, HttpStatus.CONFLICT);
        assertAccountStatus(accountId, jwt, HttpStatus.TOO_MANY_REQUESTS, HttpStatus.SERVICE_UNAVAILABLE);
        assertAccountStatus(accountId, jwt, HttpStatus.BAD_GATEWAY, HttpStatus.BAD_GATEWAY);
        assertAccountStatus(accountId, jwt, HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE);

        assertThat(logs.getOut()).doesNotContain(jwt);
    }

    private void assertAccountError(
            UUID accountId,
            String jwt,
            HttpStatus upstreamStatus,
            Class<? extends Throwable> exceptionType,
            HttpStatus ignoredExpectedStatus
    ) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(BASE_URL + "/api/integrations/accounts/" + accountId))
                .andRespond(withStatus(upstreamStatus).contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"sensitive-upstream-detail\"}"));
        assertThatThrownBy(() -> client.fetchAccount(accountId, jwt))
                .isInstanceOf(exceptionType)
                .hasMessageNotContaining("sensitive-upstream-detail")
                .hasMessageNotContaining(jwt);
        server.verify();
    }

    private void assertAccountStatus(
            UUID accountId,
            String jwt,
            HttpStatus upstreamStatus,
            HttpStatus expectedStatus
    ) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SocialAnalyticsClient client = new SocialAnalyticsClient(
                builder, new SocialServiceProperties(BASE_URL, 1000, 5000)
        );
        server.expect(requestTo(BASE_URL + "/api/integrations/accounts/" + accountId))
                .andRespond(withStatus(upstreamStatus).contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"sensitive-upstream-detail\"}"));
        assertThatThrownBy(() -> client.fetchAccount(accountId, jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(expectedStatus))
                .hasMessageNotContaining("sensitive-upstream-detail")
                .hasMessageNotContaining(jwt);
        server.verify();
    }
}
