package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsReportTable;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.web.util.UriUtils;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class YouTubeAnalyticsClientTest {

    private MockRestServiceServer mockServer;
    private YouTubeAnalyticsClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        GoogleApiProperties apiProps = new GoogleApiProperties(
                "https://oauth2.googleapis.com/token",
                "https://www.googleapis.com",
                "https://youtubeanalytics.googleapis.com",
                1000,
                1000
        );
        client = new YouTubeAnalyticsClient(builder, apiProps);
    }

    @Test
    void queriesReportAndParsesReorderedColumnHeadersDynamically(CapturedOutput logs) {
        String accessToken = "ya29.analytics-secret-token";

        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(request -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(decode(params.getFirst("ids"))).isEqualTo("channel==UC_CHANNEL_1");
                    assertThat(decode(params.getFirst("startDate"))).isEqualTo("2026-11-15");
                    assertThat(decode(params.getFirst("endDate"))).isEqualTo("2026-12-13");
                    assertThat(decode(params.getFirst("metrics"))).isEqualTo(YouTubeAnalyticsService.CHANNEL_METRICS);
                    assertThat(decode(params.getFirst("dimensions"))).isEqualTo("day");
                    assertThat(decode(params.getFirst("sort"))).isEqualTo("day");
                })
                .andRespond(withSuccess("""
                        {
                          "kind": "youtubeAnalytics#resultTable",
                          "columnHeaders": [
                            {"name": "subscribersLost", "columnType": "METRIC", "dataType": "INTEGER"},
                            {"name": "day", "columnType": "DIMENSION", "dataType": "STRING"},
                            {"name": "averageViewDuration", "columnType": "METRIC", "dataType": "FLOAT"},
                            {"name": "views", "columnType": "METRIC", "dataType": "INTEGER"},
                            {"name": "estimatedMinutesWatched", "columnType": "METRIC", "dataType": "INTEGER"},
                            {"name": "likes", "columnType": "METRIC", "dataType": "INTEGER"},
                            {"name": "comments", "columnType": "METRIC", "dataType": "INTEGER"},
                            {"name": "shares", "columnType": "METRIC", "dataType": "INTEGER"},
                            {"name": "subscribersGained", "columnType": "METRIC", "dataType": "INTEGER"}
                          ],
                          "rows": [
                            [2, "2026-12-10", 95.6, 1200, 1912, 85, 9, 4, 15]
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        AnalyticsReportTable table = client.queryChannelReport(
                accessToken,
                "UC_CHANNEL_1",
                LocalDate.of(2026, 11, 15),
                LocalDate.of(2026, 12, 13),
                YouTubeAnalyticsService.CHANNEL_METRICS,
                "day",
                "day"
        );

        assertThat(table.isEmpty()).isFalse();
        assertThat(table.rows()).hasSize(1);
        var row = table.rows().get(0);
        assertThat(row.getLocalDate("day")).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(row.getLong("views")).isEqualTo(1200L);
        assertThat(row.getLong("estimatedMinutesWatched")).isEqualTo(1912L);
        assertThat(row.getRoundedSeconds("averageViewDuration")).isEqualTo(96L);
        assertThat(row.getLong("likes")).isEqualTo(85L);
        assertThat(row.getLong("comments")).isEqualTo(9L);
        assertThat(row.getLong("shares")).isEqualTo(4L);
        assertThat(row.getLong("subscribersGained")).isEqualTo(15L);
        assertThat(row.getLong("subscribersLost")).isEqualTo(2L);
        mockServer.verify();
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(accessToken);
    }

    @Test
    void supportsVideoReportFiltersMaxResultsSortAndStringColumns(CapturedOutput logs) {
        String accessToken = "ya29.video-analytics-secret";

        // Batched video-dimension report with filters, sort=-views, and maxResults=10
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(request -> {
                    String rawQuery = request.getURI().getRawQuery();
                    assertThat(rawQuery).contains("filters=video%3D%3DVID_1%2CVID_2");
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(decode(params.getFirst("ids"))).isEqualTo("channel==UC_CHANNEL_1");
                    assertThat(decode(params.getFirst("dimensions"))).isEqualTo("video");
                    assertThat(decode(params.getFirst("filters"))).isEqualTo("video==VID_1,VID_2");
                    assertThat(decode(params.getFirst("sort"))).isEqualTo("-views");
                    assertThat(decode(params.getFirst("maxResults"))).isEqualTo("10");
                })
                .andRespond(withSuccess("""
                        {
                          "columnHeaders": [
                            {"name": "views", "columnType": "METRIC", "dataType": "INTEGER"},
                            {"name": "video", "columnType": "DIMENSION", "dataType": "STRING"},
                            {"name": "likes", "columnType": "METRIC", "dataType": "INTEGER"}
                          ],
                          "rows": [
                            [420, "VID_2", 31],
                            [180, "VID_1", 12]
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        AnalyticsReportTable table = client.queryReport(
                accessToken,
                "UC_CHANNEL_1",
                LocalDate.of(2026, 11, 15),
                LocalDate.of(2026, 12, 12),
                "views,likes",
                "video",
                "-views",
                "video==VID_1,VID_2",
                10
        );

        assertThat(table.rows()).hasSize(2);
        assertThat(table.rows().get(0).getString("video")).isEqualTo("VID_2");
        assertThat(table.rows().get(0).getLong("views")).isEqualTo(420L);
        assertThat(table.rows().get(0).getLong("likes")).isEqualTo(31L);
        assertThat(table.rows().get(1).getString("video")).isEqualTo("VID_1");
        mockServer.verify();

        // Single-video daily report with filters=video==VID_1, dimensions=day, sort=day
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andExpect(request -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(decode(params.getFirst("dimensions"))).isEqualTo("day");
                    assertThat(decode(params.getFirst("sort"))).isEqualTo("day");
                    assertThat(decode(params.getFirst("filters"))).isEqualTo("video==VID_1");
                    assertThat(params.containsKey("maxResults")).isFalse();
                })
                .andRespond(withSuccess("""
                        {
                          "columnHeaders": [
                            {"name": "day", "columnType": "DIMENSION", "dataType": "STRING"},
                            {"name": "views", "columnType": "METRIC", "dataType": "INTEGER"}
                          ],
                          "rows": [
                            ["2026-12-10", 95]
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        AnalyticsReportTable daily = client.queryReport(
                accessToken,
                "UC_CHANNEL_1",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 10),
                "views",
                "day",
                "day",
                "video==VID_1",
                null
        );
        assertThat(daily.rows()).hasSize(1);
        assertThat(daily.rows().get(0).getLocalDate("day")).isEqualTo(LocalDate.of(2026, 12, 10));
        mockServer.verify();

        assertThat(logs.getOut() + logs.getErr()).doesNotContain(accessToken);
    }

    @Test
    void rejectsNonPositiveMaxResultsAndMissingOrBlankVideoDimensionValues() {
        assertThatThrownBy(() -> client.queryReport(
                "ya29.valid", "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                "views", "video", "-views", null, 0
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxResults");

        assertThatThrownBy(() -> client.queryReport(
                "ya29.valid", "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                "views", "video", "-views", null, -5
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxResults");
        mockServer.verify();

        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withSuccess("""
                        {
                          "columnHeaders": [
                            {"name": "video", "columnType": "DIMENSION", "dataType": "STRING"},
                            {"name": "views", "columnType": "METRIC", "dataType": "INTEGER"}
                          ],
                          "rows": [
                            [null, 10],
                            ["   ", 20]
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        AnalyticsReportTable malformedRows = client.queryReport(
                "ya29.valid", "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                "views", "video", "-views", null, 10
        );
        assertThat(malformedRows.rows()).hasSize(2);
        assertThatThrownBy(() -> malformedRows.rows().get(0).getString("video"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> malformedRows.rows().get(1).getString("video"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();
    }

    @Test
    void handlesEmptyAndMissingRowsWithoutFailing() {
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withSuccess("""
                        {
                          "columnHeaders": [{"name": "views"}],
                          "rows": []
                        }
                        """, MediaType.APPLICATION_JSON));

        AnalyticsReportTable emptyRows = client.queryChannelReport(
                "ya29.valid", "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 13), "views", null, null
        );
        assertThat(emptyRows.isEmpty()).isTrue();
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withSuccess("""
                        {
                          "columnHeaders": [{"name": "views"}]
                        }
                        """, MediaType.APPLICATION_JSON));

        AnalyticsReportTable omittedRows = client.queryChannelReport(
                "ya29.valid", "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 13), "views", null, null
        );
        assertThat(omittedRows.isEmpty()).isTrue();
        mockServer.verify();
    }

    @Test
    void rejectsNonEmptyRowsMissingExpectedColumnHeaderInsteadOfReturningZero() {
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withSuccess("""
                        {
                          "columnHeaders": [
                            {"name": "views", "columnType": "METRIC", "dataType": "INTEGER"}
                          ],
                          "rows": [
                            [150]
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.queryChannelReport(
                "ya29.valid", "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                "views,likes", null, null
        ))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();
    }

    @Test
    void distinguishesQuota403VsPermission403AndHandlesMalformed403ErrorBodySafely(CapturedOutput logs) {
        String secretToken = "ya29.secret-403-token";

        // Quota exceeded 403 -> 503 Service Unavailable
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {
                                  "error": {
                                    "code": 403,
                                    "message": "The request cannot be completed because you have exceeded your quota.",
                                    "errors": [
                                      {"reason": "quotaExceeded", "domain": "youtube.quota"}
                                    ]
                                  }
                                }
                                """));

        assertThatThrownBy(() -> client.queryChannelReport(
                secretToken, "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), "views", null, null
        ))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> {
                    SocialIntegrationException integrationEx = (SocialIntegrationException) ex;
                    assertThat(integrationEx.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(integrationEx.getMessage()).contains("quota or rate limit");
                    assertThat(integrationEx.getMessage()).doesNotContain("you have exceeded your quota", secretToken);
                });
        mockServer.verify();

        // userRateLimitExceeded 403 -> 503 Service Unavailable
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {
                                  "error": {
                                    "code": 403,
                                    "errors": [{"reason": "userRateLimitExceeded"}]
                                  }
                                }
                                """));

        assertThatThrownBy(() -> client.queryChannelReport(
                secretToken, "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), "views", null, null
        ))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        mockServer.verify();

        // Genuine insufficient permission 403 -> 403 Forbidden
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {
                                  "error": {
                                    "code": 403,
                                    "message": "Insufficient Permission raw-secret-body",
                                    "errors": [{"reason": "insufficientPermissions"}]
                                  }
                                }
                                """));

        assertThatThrownBy(() -> client.queryChannelReport(
                secretToken, "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), "views", null, null
        ))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> {
                    SocialIntegrationException integrationEx = (SocialIntegrationException) ex;
                    assertThat(integrationEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(integrationEx.getMessage()).doesNotContain("raw-secret-body", secretToken);
                });
        mockServer.verify();

        // Malformed / non-JSON 403 body -> safely falls back to 403 Forbidden without leaking body
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("<html>raw html error secret-body</html>"));

        assertThatThrownBy(() -> client.queryChannelReport(
                secretToken, "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), "views", null, null
        ))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> {
                    SocialIntegrationException integrationEx = (SocialIntegrationException) ex;
                    assertThat(integrationEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(integrationEx.getMessage()).doesNotContain("raw html error", secretToken);
                });
        mockServer.verify();

        assertThat(logs.getOut() + logs.getErr())
                .doesNotContain(secretToken, "raw-secret-body", "raw html error", "you have exceeded your quota");
    }

    @Test
    void classifiesHttp4004014034295xxAndTimeoutsSafely(CapturedOutput logs) {
        String secretToken = "ya29.secret-analytics-token";

        assertStatusMapping(secretToken, HttpStatus.BAD_REQUEST, SocialIntegrationException.class, HttpStatus.BAD_REQUEST);
        assertStatusMapping(secretToken, HttpStatus.FORBIDDEN, SocialIntegrationException.class, HttpStatus.FORBIDDEN);
        assertStatusMapping(secretToken, HttpStatus.TOO_MANY_REQUESTS, SocialIntegrationException.class, HttpStatus.SERVICE_UNAVAILABLE);
        assertStatusMapping(secretToken, HttpStatus.INTERNAL_SERVER_ERROR, SocialIntegrationException.class, HttpStatus.BAD_GATEWAY);

        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"error\":\"unauthorized " + secretToken + "\"}"));

        assertThatThrownBy(() -> client.queryChannelReport(
                secretToken, "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 13), "views", null, null
        )).isInstanceOf(GoogleAuthorizationRevokedException.class);
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(request -> {
                    throw new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout"));
                });

        assertThatThrownBy(() -> client.queryChannelReport(
                secretToken, "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 13), "views", null, null
        ))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();

        assertThat(logs.getOut() + logs.getErr()).doesNotContain(secretToken, "raw-google-secret");
    }

    private void assertStatusMapping(
            String accessToken,
            HttpStatus googleStatus,
            Class<? extends RuntimeException> expectedException,
            HttpStatus expectedMappedStatus
    ) {
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://youtubeanalytics.googleapis.com/v2/reports?")))
                .andRespond(withStatus(googleStatus).body("{\"error\":\"raw-google-secret\"}"));

        assertThatThrownBy(() -> client.queryChannelReport(
                accessToken, "UC_1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 13), "views", null, null
        ))
                .isInstanceOf(expectedException)
                .satisfies(ex -> {
                    SocialIntegrationException integrationEx = (SocialIntegrationException) ex;
                    assertThat(integrationEx.getStatus()).isEqualTo(expectedMappedStatus);
                    assertThat(integrationEx.getMessage()).doesNotContain("raw-google-secret", accessToken);
                });
        mockServer.verify();
    }

    private String decode(String value) {
        return UriUtils.decode(value, StandardCharsets.UTF_8);
    }
}
