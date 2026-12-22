package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidIdeationRequestException;
import com.crewmate.aigen.config.ContentServiceProperties;
import com.crewmate.aigen.dto.IdeaVaultItemDto;
import com.crewmate.aigen.dto.PagedIdeaVaultDto;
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

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.List;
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
class ContentIdeaClientTest {

    private static final String BASE_URL = "http://localhost:8082";

    @Test
    void fetchesPagedIdeasWithBearerJwtAndExactPaginationParams(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ContentIdeaClient client = new ContentIdeaClient(
                builder,
                new ContentServiceProperties(BASE_URL, 2000, 3000)
        );

        UUID ideaId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String jwt = "header.payload.creator-ideas-jwt";

        server.expect(requestTo(startsWith(BASE_URL + "/api/ideas?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(req -> {
                    MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(req.getURI())
                            .build()
                            .getQueryParams();
                    assertThat(params.getFirst("page")).isEqualTo("0");
                    assertThat(params.getFirst("size")).isEqualTo("50");
                    assertThat(params.containsKey("userId")).isFalse();
                })
                .andRespond(withSuccess("""
                        {
                          "content": [
                            {
                              "id": "%s",
                              "userId": "%s",
                              "title": "Spring Security Resource Server Deep Dive",
                              "description": "Walkthrough of HS256 JWT validation",
                              "category": "Backend Engineering",
                              "status": "IDEA",
                              "createdAt": "2026-12-10T10:00:00Z",
                              "updatedAt": "2026-12-11T12:00:00Z"
                            }
                          ],
                          "page": 0,
                          "size": 50,
                          "totalElements": 1,
                          "totalPages": 1,
                          "last": true
                        }
                        """.formatted(ideaId, userId), MediaType.APPLICATION_JSON));

        PagedIdeaVaultDto result = client.fetchRecentIdeas(jwt);

        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(50);
        assertThat(result.totalElements()).isEqualTo(1L);
        assertThat(result.totalPages()).isEqualTo(1);
        assertThat(result.last()).isTrue();
        assertThat(result.content()).hasSize(1);

        IdeaVaultItemDto item = result.content().getFirst();
        assertThat(item.id()).isEqualTo(ideaId);
        assertThat(item.title()).isEqualTo("Spring Security Resource Server Deep Dive");
        assertThat(item.description()).isEqualTo("Walkthrough of HS256 JWT validation");
        assertThat(item.category()).isEqualTo("Backend Engineering");
        assertThat(item.status()).isEqualTo("IDEA");
        assertThat(item.createdAt()).isEqualTo(Instant.parse("2026-12-10T10:00:00Z"));
        assertThat(item.updatedAt()).isEqualTo(Instant.parse("2026-12-11T12:00:00Z"));

        assertThat(logs.getOut() + logs.getErr()).doesNotContain(jwt);
        server.verify();
    }

    @Test
    void enforcesPageSizeBoundsAndNormalizesEmptyAndNullCollections(CapturedOutput logs) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ContentIdeaClient client = new ContentIdeaClient(
                builder,
                new ContentServiceProperties(BASE_URL, 2000, 3000)
        );
        String jwt = "header.payload.bounds-jwt";

        // Invalid page sizes fail before making any HTTP call
        for (int badSize : List.of(-5, 0, 51)) {
            assertThatThrownBy(() -> client.fetchRecentIdeas(jwt, badSize))
                    .isInstanceOf(InvalidIdeationRequestException.class);
        }
        for (String badToken : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> client.fetchRecentIdeas(badToken, 10))
                    .isInstanceOf(AiGenerationException.class)
                    .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus())
                            .isEqualTo(HttpStatus.UNAUTHORIZED));
        }

        // Empty Idea Vault
        server.expect(requestTo(BASE_URL + "/api/ideas?page=0&size=1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andRespond(withSuccess("""
                        {
                          "content": [],
                          "page": 0,
                          "size": 1,
                          "totalElements": 0,
                          "totalPages": 0,
                          "last": true
                        }
                        """, MediaType.APPLICATION_JSON));
        PagedIdeaVaultDto empty = client.fetchRecentIdeas(jwt, 1);
        assertThat(empty.content()).isEmpty();
        assertThat(empty.totalElements()).isZero();
        server.verify();

        // Null content field normalized to empty list
        server.reset();
        server.expect(requestTo(BASE_URL + "/api/ideas?page=0&size=20"))
                .andRespond(withSuccess("""
                        {
                          "content": null,
                          "page": 0,
                          "size": 20,
                          "totalElements": 0,
                          "totalPages": 0,
                          "last": true
                        }
                        """, MediaType.APPLICATION_JSON));
        PagedIdeaVaultDto nullContent = client.fetchRecentIdeas(jwt, 20);
        assertThat(nullContent.content()).isEmpty();
        server.verify();

        // Null element inside content list filtered cleanly
        server.reset();
        UUID validId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/ideas?page=0&size=10"))
                .andRespond(withSuccess("""
                        {
                          "content": [
                            null,
                            {
                              "id": "%s",
                              "title": "Valid Idea",
                              "description": null,
                              "category": null,
                              "status": "PLANNED",
                              "createdAt": "2026-12-10T10:00:00Z",
                              "updatedAt": "2026-12-10T10:00:00Z"
                            }
                          ],
                          "page": 0,
                          "size": 10,
                          "totalElements": 1,
                          "totalPages": 1,
                          "last": true
                        }
                        """.formatted(validId), MediaType.APPLICATION_JSON));
        PagedIdeaVaultDto mixed = client.fetchRecentIdeas(jwt, 10);
        assertThat(mixed.content()).hasSize(1);
        assertThat(mixed.content().getFirst().id()).isEqualTo(validId);
        assertThat(mixed.content().getFirst().title()).isEqualTo("Valid Idea");
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(jwt);
        server.verify();
    }

    @Test
    void sanitizesHttpErrorsTimeoutsAndNullBodyWithoutLeakingJwtOrBodies(CapturedOutput logs) {
        String sensitiveJwt = "secret-idea-client-jwt";

        assertStatusMapping(sensitiveJwt, HttpStatus.UNAUTHORIZED, "raw-401-body " + sensitiveJwt, HttpStatus.UNAUTHORIZED);
        assertStatusMapping(sensitiveJwt, HttpStatus.FORBIDDEN, "raw-403-body", HttpStatus.FORBIDDEN);
        assertStatusMapping(sensitiveJwt, HttpStatus.BAD_REQUEST, "raw-400-body", HttpStatus.BAD_REQUEST);
        assertStatusMapping(sensitiveJwt, HttpStatus.TOO_MANY_REQUESTS, "raw-429-body", HttpStatus.SERVICE_UNAVAILABLE);
        assertStatusMapping(sensitiveJwt, HttpStatus.INTERNAL_SERVER_ERROR, "raw-500-stacktrace", HttpStatus.BAD_GATEWAY);
        assertStatusMapping(sensitiveJwt, HttpStatus.BAD_GATEWAY, "raw-502-body", HttpStatus.BAD_GATEWAY);
        assertStatusMapping(sensitiveJwt, HttpStatus.SERVICE_UNAVAILABLE, "raw-503-body", HttpStatus.SERVICE_UNAVAILABLE);

        // Null body -> 502 BAD_GATEWAY
        RestClient.Builder emptyBodyBuilder = RestClient.builder();
        MockRestServiceServer emptyBodyServer = MockRestServiceServer.bindTo(emptyBodyBuilder).build();
        ContentIdeaClient emptyBodyClient = new ContentIdeaClient(
                emptyBodyBuilder, new ContentServiceProperties(BASE_URL, 2000, 3000)
        );
        emptyBodyServer.expect(requestTo(BASE_URL + "/api/ideas?page=0&size=50"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> emptyBodyClient.fetchRecentIdeas(sensitiveJwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY))
                .hasMessageNotContaining(sensitiveJwt);
        emptyBodyServer.verify();

        // Connection timeout & read timeout -> 503 SERVICE_UNAVAILABLE
        for (Exception ioEx : List.of(
                new ConnectException("connect timed out"),
                new SocketTimeoutException("read timed out")
        )) {
            RestClient.Builder timeoutBuilder = RestClient.builder();
            MockRestServiceServer timeoutServer = MockRestServiceServer.bindTo(timeoutBuilder).build();
            ContentIdeaClient timeoutClient = new ContentIdeaClient(
                    timeoutBuilder, new ContentServiceProperties(BASE_URL, 2000, 3000)
            );
            timeoutServer.expect(requestTo(BASE_URL + "/api/ideas?page=0&size=50"))
                    .andRespond(req -> {
                        throw new ResourceAccessException("I/O failure", (java.io.IOException) ioEx);
                    });
            assertThatThrownBy(() -> timeoutClient.fetchRecentIdeas(sensitiveJwt))
                    .isInstanceOf(AiGenerationException.class)
                    .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                    .hasMessageNotContaining("timed out")
                    .hasMessageNotContaining(BASE_URL)
                    .hasMessageNotContaining(sensitiveJwt);
            timeoutServer.verify();
        }

        assertThat(logs.getOut() + logs.getErr()).doesNotContain(sensitiveJwt);
    }

    private void assertStatusMapping(
            String jwt,
            HttpStatus upstreamStatus,
            String rawBody,
            HttpStatus expectedStatus
    ) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ContentIdeaClient client = new ContentIdeaClient(
                builder,
                new ContentServiceProperties(BASE_URL, 2000, 3000)
        );
        server.expect(requestTo(BASE_URL + "/api/ideas?page=0&size=50"))
                .andRespond(withStatus(upstreamStatus).contentType(MediaType.APPLICATION_JSON).body(rawBody));

        assertThatThrownBy(() -> client.fetchRecentIdeas(jwt))
                .isInstanceOf(AiGenerationException.class)
                .satisfies(ex -> assertThat(((AiGenerationException) ex).getStatus()).isEqualTo(expectedStatus))
                .hasMessageNotContaining(rawBody)
                .hasMessageNotContaining(jwt)
                .hasMessageNotContaining(BASE_URL);
        server.verify();
    }
}
