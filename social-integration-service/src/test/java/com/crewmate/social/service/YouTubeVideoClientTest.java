package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.service.YouTubeVideoClient.PlaylistVideoPage;
import com.crewmate.social.service.YouTubeVideoClient.VideoMetadata;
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
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class YouTubeVideoClientTest {

    private MockRestServiceServer mockServer;
    private YouTubeVideoClient client;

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
        client = new YouTubeVideoClient(builder, apiProps);
    }

    @Test
    void resolvesUploadsPlaylistIdFromChannelsEndpointWithoutMutatingChannelId(CapturedOutput logs) {
        String accessToken = "ya29.video-secret-token";

        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/channels?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(request -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(decode(params.getFirst("part"))).isEqualTo("contentDetails");
                    assertThat(decode(params.getFirst("id"))).isEqualTo("UC_TEST_CHANNEL");
                })
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {
                              "contentDetails": {
                                "relatedPlaylists": {
                                  "uploads": "UU_CUSTOM_PLAYLIST_123"
                                }
                              }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        String uploadsId = client.resolveUploadsPlaylistId(accessToken, "UC_TEST_CHANNEL");

        assertThat(uploadsId).isEqualTo("UU_CUSTOM_PLAYLIST_123");
        mockServer.verify();
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(accessToken);
    }

    @Test
    void listsUploadedVideosWithPaginationTokensAndHandlesEmptyPlaylists() {
        String accessToken = "ya29.playlist-token";

        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/playlistItems?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(request -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(decode(params.getFirst("part"))).isEqualTo("contentDetails");
                    assertThat(decode(params.getFirst("playlistId"))).isEqualTo("UU_PLAYLIST");
                    assertThat(decode(params.getFirst("maxResults"))).isEqualTo("5");
                    assertThat(decode(params.getFirst("pageToken"))).isEqualTo("CAUQAA");
                })
                .andRespond(withSuccess("""
                        {
                          "nextPageToken": "NEXT_TOKEN_2",
                          "prevPageToken": "PREV_TOKEN_0",
                          "pageInfo": {
                            "totalResults": 24,
                            "resultsPerPage": 5
                          },
                          "items": [
                            {"contentDetails": {"videoId": "vid_1"}},
                            {"contentDetails": {"videoId": "vid_2"}}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        PlaylistVideoPage page = client.listUploadedVideos(accessToken, "UU_PLAYLIST", 5, "CAUQAA");
        assertThat(page.videoIds()).containsExactly("vid_1", "vid_2");
        assertThat(page.nextPageToken()).isEqualTo("NEXT_TOKEN_2");
        assertThat(page.prevPageToken()).isEqualTo("PREV_TOKEN_0");
        assertThat(page.totalResults()).isEqualTo(24);
        mockServer.verify();

        // Empty playlist returns empty ID list safely
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/playlistItems?")))
                .andExpect(request -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(decode(params.getFirst("maxResults"))).isEqualTo("10");
                    assertThat(params.containsKey("pageToken")).isFalse();
                })
                .andRespond(withSuccess("""
                        {
                          "pageInfo": {"totalResults": 0},
                          "items": []
                        }
                        """, MediaType.APPLICATION_JSON));

        PlaylistVideoPage emptyPage = client.listUploadedVideos(accessToken, "UU_EMPTY", null, null);
        assertThat(emptyPage.videoIds()).isEmpty();
        assertThat(emptyPage.nextPageToken()).isNull();
        assertThat(emptyPage.prevPageToken()).isNull();
        assertThat(emptyPage.totalResults()).isZero();
        mockServer.verify();
    }

    @Test
    void fetchesBatchedMetadataWithDurationParsingThumbnailPreferenceAndMissingOptionalFields() {
        String accessToken = "ya29.metadata-token";

        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(request -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(decode(params.getFirst("part"))).isEqualTo("snippet,contentDetails,status");
                    assertThat(decode(params.getFirst("id"))).isEqualTo("vid_high,vid_default,vid_malformed");
                })
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {
                              "id": "vid_high",
                              "snippet": {
                                "channelId": "UC_OWNER",
                                "title": "Full Metadata Video",
                                "description": "Video description",
                                "publishedAt": "2026-12-01T10:15:30Z",
                                "thumbnails": {
                                  "default": {"url": "https://img/default.jpg"},
                                  "medium": {"url": "https://img/medium.jpg"},
                                  "high": {"url": "https://img/high.jpg"}
                                }
                              },
                              "contentDetails": {"duration": "PT4M13S"},
                              "status": {"privacyStatus": "public"}
                            },
                            {
                              "id": "vid_default",
                              "snippet": {
                                "channelId": "UC_OWNER",
                                "title": "Fallback Thumbnail Video",
                                "thumbnails": {
                                  "default": {"url": "https://img/only-default.jpg"}
                                }
                              },
                              "contentDetails": {"duration": "PT45S"}
                            },
                            {
                              "id": "vid_malformed",
                              "snippet": {
                                "channelId": "UC_OWNER",
                                "title": "Malformed Duration Video",
                                "publishedAt": "not-an-instant"
                              },
                              "contentDetails": {"duration": "INVALID_ISO_DURATION"}
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        List<VideoMetadata> metadata = client.fetchVideosMetadata(
                accessToken,
                List.of("vid_high", "vid_default", "vid_malformed")
        );

        assertThat(metadata).hasSize(3);

        VideoMetadata high = metadata.get(0);
        assertThat(high.videoId()).isEqualTo("vid_high");
        assertThat(high.channelId()).isEqualTo("UC_OWNER");
        assertThat(high.title()).isEqualTo("Full Metadata Video");
        assertThat(high.description()).isEqualTo("Video description");
        assertThat(high.publishedAt()).isEqualTo(Instant.parse("2026-12-01T10:15:30Z"));
        assertThat(high.thumbnailUrl()).isEqualTo("https://img/high.jpg");
        assertThat(high.durationSeconds()).isEqualTo(253L);
        assertThat(high.privacyStatus()).isEqualTo("public");

        VideoMetadata defaultOnly = metadata.get(1);
        assertThat(defaultOnly.description()).isEmpty();
        assertThat(defaultOnly.publishedAt()).isNull();
        assertThat(defaultOnly.thumbnailUrl()).isEqualTo("https://img/only-default.jpg");
        assertThat(defaultOnly.durationSeconds()).isEqualTo(45L);
        assertThat(defaultOnly.privacyStatus()).isNull();

        VideoMetadata malformed = metadata.get(2);
        assertThat(malformed.publishedAt()).isNull();
        assertThat(malformed.thumbnailUrl()).isNull();
        assertThat(malformed.durationSeconds()).isNull();

        mockServer.verify();
    }

    @Test
    void rejectsInvalidPageSizesAndBatchSizesOver50BeforeCallingGoogle() {
        assertThatThrownBy(() -> client.listUploadedVideos("ya29.valid", "UU_1", 0, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 and 10");
        assertThatThrownBy(() -> client.listUploadedVideos("ya29.valid", "UU_1", 11, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 and 10");

        List<String> fiftyOneIds = IntStream.rangeClosed(1, 51)
                .mapToObj(i -> "vid_" + i)
                .toList();
        assertThatThrownBy(() -> client.fetchVideosMetadata("ya29.valid", fiftyOneIds))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("50");

        assertThatThrownBy(() -> client.fetchVideosMetadata("ya29.valid", List.of("vid_1", " ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");

        mockServer.verify();
    }

    @Test
    void classifiesGoogleDataApiErrorsAndTimeoutsWithoutLeakingTokensOrBodies(CapturedOutput logs) {
        String secretToken = "ya29.secret-video-token";

        // 400 -> 400
        assertErrorMapping(secretToken, HttpStatus.BAD_REQUEST, "{\"error\":\"raw-google-400\"}", HttpStatus.BAD_REQUEST);

        // 403 quotaExceeded -> 503
        assertErrorMapping(
                secretToken,
                HttpStatus.FORBIDDEN,
                "{\"error\":{\"code\":403,\"errors\":[{\"reason\":\"quotaExceeded\"}]}}",
                HttpStatus.SERVICE_UNAVAILABLE
        );

        // 403 insufficientPermissions -> 403
        assertErrorMapping(
                secretToken,
                HttpStatus.FORBIDDEN,
                "{\"error\":{\"code\":403,\"message\":\"raw-permission-secret\",\"errors\":[{\"reason\":\"insufficientPermissions\"}]}}",
                HttpStatus.FORBIDDEN
        );

        // 404 -> 404
        assertErrorMapping(secretToken, HttpStatus.NOT_FOUND, "{\"error\":\"raw-not-found\"}", HttpStatus.NOT_FOUND);

        // 429 -> 503
        assertErrorMapping(secretToken, HttpStatus.TOO_MANY_REQUESTS, "{\"error\":\"rate-limit\"}", HttpStatus.SERVICE_UNAVAILABLE);

        // 500 -> 502
        assertErrorMapping(secretToken, HttpStatus.INTERNAL_SERVER_ERROR, "{\"error\":\"server-error\"}", HttpStatus.BAD_GATEWAY);

        // 401 -> GoogleAuthorizationRevokedException
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"error\":\"unauthorized " + secretToken + "\"}"));
        assertThatThrownBy(() -> client.fetchVideosMetadata(secretToken, List.of("vid_1")))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        mockServer.verify();

        // Timeout -> 502
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andRespond(request -> {
                    throw new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout"));
                });
        assertThatThrownBy(() -> client.fetchVideosMetadata(secretToken, List.of("vid_1")))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();

        // Malformed / non-JSON 403 body -> safely falls back to 403 Forbidden without leaking body
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("<html>forbidden-raw-html-secret</html>"));
        assertThatThrownBy(() -> client.fetchVideosMetadata(secretToken, List.of("vid_1")))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> {
                    SocialIntegrationException integrationEx = (SocialIntegrationException) ex;
                    assertThat(integrationEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(integrationEx.getMessage())
                            .doesNotContain("forbidden-raw-html-secret", secretToken);
                });
        mockServer.verify();

        assertThat(logs.getOut() + logs.getErr())
                .doesNotContain(
                        secretToken,
                        "raw-google-400",
                        "raw-permission-secret",
                        "raw-not-found",
                        "forbidden-raw-html-secret"
                );
    }

    @Test
    void handlesUploadsPlaylistResolutionFailuresAndInputValidation(CapturedOutput logs) {
        String secretToken = "ya29.uploads-secret-token";

        // Blank token and blank channel ID fail fast without calling Google
        assertThatThrownBy(() -> client.resolveUploadsPlaylistId("  ", "UC_1"))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        assertThatThrownBy(() -> client.resolveUploadsPlaylistId(secretToken, " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("channel ID");
        mockServer.verify();

        // Empty items -> 404 Not Found
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/channels?")))
                .andRespond(withSuccess("{\"items\": []}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.resolveUploadsPlaylistId(secretToken, "UC_MISSING"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));
        mockServer.verify();

        // Missing items -> 502 Bad Gateway
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/channels?")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.resolveUploadsPlaylistId(secretToken, "UC_NULL_ITEMS"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();

        // Missing contentDetails -> 502
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/channels?")))
                .andRespond(withSuccess("{\"items\": [{}]}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.resolveUploadsPlaylistId(secretToken, "UC_NO_DETAILS"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();

        // Missing relatedPlaylists -> 502
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/channels?")))
                .andRespond(withSuccess("{\"items\": [{\"contentDetails\": {}}]}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.resolveUploadsPlaylistId(secretToken, "UC_NO_RELATED"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();

        // Blank uploads playlist ID -> 502
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/channels?")))
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {"contentDetails": {"relatedPlaylists": {"uploads": "   "}}}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.resolveUploadsPlaylistId(secretToken, "UC_BLANK_UPLOADS"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(secretToken);
    }

    @Test
    void handlesPlaylistPaginationEdgeCasesAndPlaylistApiErrors(CapturedOutput logs) {
        String secretToken = "ya29.playlist-edge-secret";

        // Blank uploadsPlaylistId fails fast without calling Google
        assertThatThrownBy(() -> client.listUploadedVideos(secretToken, "  ", 10, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("playlist ID");
        mockServer.verify();

        // Missing items -> empty list, missing pageInfo -> totalResults falls back to 0, blank pageToken omitted
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/playlistItems?")))
                .andExpect(request -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(params.containsKey("pageToken")).isFalse();
                })
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        PlaylistVideoPage omittedItemsPage = client.listUploadedVideos(secretToken, "UU_1", 10, "   ");
        assertThat(omittedItemsPage.videoIds()).isEmpty();
        assertThat(omittedItemsPage.totalResults()).isZero();
        mockServer.verify();

        // Null item, missing contentDetails, blank videoId skipped; missing pageInfo falls back to parsed videoIds.size()
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/playlistItems?")))
                .andRespond(withSuccess("""
                        {
                          "items": [
                            null,
                            {},
                            {"contentDetails": {"videoId": "   "}},
                            {"contentDetails": {"videoId": " vid_valid_1 "}},
                            {"contentDetails": {"videoId": "vid_valid_2"}}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));
        PlaylistVideoPage filteredPage = client.listUploadedVideos(secretToken, "UU_1", 10, null);
        assertThat(filteredPage.videoIds()).containsExactly("vid_valid_1", "vid_valid_2");
        assertThat(filteredPage.totalResults()).isEqualTo(2);
        mockServer.verify();

        // Playlist API errors (404, quota 403 -> 503, 401)
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/playlistItems?")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body("{\"error\":\"playlist-raw-404\"}"));
        assertThatThrownBy(() -> client.listUploadedVideos(secretToken, "UU_MISSING", 10, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> {
                    SocialIntegrationException integrationEx = (SocialIntegrationException) ex;
                    assertThat(integrationEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(integrationEx.getMessage()).doesNotContain("playlist-raw-404", secretToken);
                });
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/playlistItems?")))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"errors\":[{\"reason\":\"rateLimitExceeded\"}]}}"));
        assertThatThrownBy(() -> client.listUploadedVideos(secretToken, "UU_1", 10, null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/playlistItems?")))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"error\":\"unauthorized-playlist\"}"));
        assertThatThrownBy(() -> client.listUploadedVideos(secretToken, "UU_1", 10, null))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        mockServer.verify();

        assertThat(logs.getOut() + logs.getErr())
                .doesNotContain(secretToken, "playlist-raw-404", "unauthorized-playlist");
    }

    @Test
    void handlesEmptyVideoListsEmptyItemsThumbnailFallbacksAndDurationEdgeCases() {
        String accessToken = "ya29.edge-metadata-token";

        // Null and empty videoIds list cause zero HTTP calls
        assertThat(client.fetchVideosMetadata(accessToken, null)).isEmpty();
        assertThat(client.fetchVideosMetadata(accessToken, List.of())).isEmpty();
        mockServer.verify();

        // Empty and omitted items from videos.list return empty list
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andRespond(withSuccess("{\"items\": []}", MediaType.APPLICATION_JSON));
        assertThat(client.fetchVideosMetadata(accessToken, List.of("vid_1"))).isEmpty();
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertThat(client.fetchVideosMetadata(accessToken, List.of("vid_1"))).isEmpty();
        mockServer.verify();

        // Medium thumbnail fallback (missing high or blank high), default thumbnail fallback,
        // missing contentDetails, PT0S -> 0, negative duration -> null, missing optional snippet/status
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {
                              "id": "vid_medium_pref",
                              "snippet": {
                                "channelId": "UC_1",
                                "title": "Medium Preferred",
                                "thumbnails": {
                                  "high": {"url": "   "},
                                  "medium": {"url": "https://img/medium-pref.jpg"},
                                  "default": {"url": "https://img/default-fallback.jpg"}
                                }
                              },
                              "contentDetails": {"duration": "PT0S"}
                            },
                            {
                              "id": "vid_default_blank_higher",
                              "snippet": {
                                "channelId": "UC_1",
                                "title": "Default Fallback",
                                "thumbnails": {
                                  "medium": {"url": " "},
                                  "default": {"url": "https://img/default-only.jpg"}
                                }
                              },
                              "contentDetails": {"duration": "-PT5S"}
                            },
                            {
                              "id": "vid_minimal"
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        List<VideoMetadata> metadata = client.fetchVideosMetadata(
                accessToken,
                List.of("vid_medium_pref", "vid_default_blank_higher", "vid_minimal")
        );
        assertThat(metadata).hasSize(3);

        VideoMetadata mediumPref = metadata.get(0);
        assertThat(mediumPref.thumbnailUrl()).isEqualTo("https://img/medium-pref.jpg");
        assertThat(mediumPref.durationSeconds()).isZero();

        VideoMetadata defaultFallback = metadata.get(1);
        assertThat(defaultFallback.thumbnailUrl()).isEqualTo("https://img/default-only.jpg");
        assertThat(defaultFallback.durationSeconds()).isNull();

        VideoMetadata minimal = metadata.get(2);
        assertThat(minimal.videoId()).isEqualTo("vid_minimal");
        assertThat(minimal.channelId()).isNull();
        assertThat(minimal.title()).isEmpty();
        assertThat(minimal.description()).isEmpty();
        assertThat(minimal.publishedAt()).isNull();
        assertThat(minimal.thumbnailUrl()).isNull();
        assertThat(minimal.durationSeconds()).isNull();
        assertThat(minimal.privacyStatus()).isNull();

        mockServer.verify();
    }

    private void assertErrorMapping(
            String accessToken,
            HttpStatus googleStatus,
            String body,
            HttpStatus expectedMappedStatus
    ) {
        mockServer.reset();
        mockServer.expect(requestTo(startsWith("https://www.googleapis.com/youtube/v3/videos?")))
                .andRespond(withStatus(googleStatus).contentType(MediaType.APPLICATION_JSON).body(body));

        assertThatThrownBy(() -> client.fetchVideosMetadata(accessToken, List.of("vid_1")))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> {
                    SocialIntegrationException integrationEx = (SocialIntegrationException) ex;
                    assertThat(integrationEx.getStatus()).isEqualTo(expectedMappedStatus);
                    assertThat(integrationEx.getMessage()).doesNotContain(accessToken, "raw-google-400", "raw-permission-secret", "raw-not-found");
                });
        mockServer.verify();
    }

    private String decode(String value) {
        return UriUtils.decode(value, StandardCharsets.UTF_8);
    }
}
