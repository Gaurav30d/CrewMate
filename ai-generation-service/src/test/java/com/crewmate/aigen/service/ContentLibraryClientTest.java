package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.ResourceNotFoundException;
import com.crewmate.aigen.config.ContentServiceProperties;
import com.crewmate.aigen.dto.LibrarySourceItemDto;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ContentLibraryClientTest {

    private static final String BASE_URL = "http://localhost:8082";

    @Test
    void fetchLibraryItemForwardsExactBearerJwtAndParsesResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ContentLibraryClient client = new ContentLibraryClient(
                builder,
                new ContentServiceProperties(BASE_URL, 1000, 1000)
        );

        UUID itemId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String jwt = "header.payload.signature-token";

        server.expect(requestTo(BASE_URL + "/api/library/" + itemId))
                .andExpect(req -> {
                    assertThat(req.getMethod()).isEqualTo(HttpMethod.GET);
                    assertThat(req.getHeaders().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer " + jwt);
                })
                .andRespond(withSuccess(
                        """
                        {
                          "id": "%s",
                          "userId": "%s",
                          "title": "JWT Issuer Pitfalls",
                          "contentType": "SCRIPT",
                          "content": "Always validate signature, exp, and iss.",
                          "createdAt": "2026-12-10T10:00:00Z",
                          "updatedAt": "2026-12-10T10:00:00Z"
                        }
                        """.formatted(itemId, userId),
                        MediaType.APPLICATION_JSON
                ));

        LibrarySourceItemDto result = client.fetchLibraryItem(itemId, jwt);

        assertThat(result.id()).isEqualTo(itemId);
        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.title()).isEqualTo("JWT Issuer Pitfalls");
        assertThat(result.contentType()).isEqualTo("SCRIPT");
        assertThat(result.content()).isEqualTo("Always validate signature, exp, and iss.");
        server.verify();
    }

    @Test
    void mapsNotFoundResponseToResourceNotFoundException() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ContentLibraryClient client = new ContentLibraryClient(
                builder,
                new ContentServiceProperties(BASE_URL, 1000, 1000)
        );

        UUID itemId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/library/" + itemId))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"Content item not found\"}"));

        assertThatThrownBy(() -> client.fetchLibraryItem(itemId, "jwt-token"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Content library item not found");
        server.verify();
    }

    @Test
    void mapsUnauthorizedForbidden5xxAndTimeoutsToSanitizedAiGenerationException() {
        String sensitiveJwt = "secret-bearer-jwt-value";

        // 401 Unauthorized
        RestClient.Builder builder401 = RestClient.builder();
        MockRestServiceServer server401 = MockRestServiceServer.bindTo(builder401).build();
        ContentLibraryClient client401 = new ContentLibraryClient(
                builder401,
                new ContentServiceProperties(BASE_URL, 1000, 1000)
        );
        UUID id401 = UUID.randomUUID();
        server401.expect(requestTo(BASE_URL + "/api/library/" + id401))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("Upstream token rejected: " + sensitiveJwt));

        assertThatThrownBy(() -> client401.fetchLibraryItem(id401, sensitiveJwt))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to retrieve content library item. Please try again later.")
                .hasMessageNotContaining(sensitiveJwt)
                .hasMessageNotContaining(BASE_URL);
        server401.verify();

        // 403 Forbidden
        RestClient.Builder builder403 = RestClient.builder();
        MockRestServiceServer server403 = MockRestServiceServer.bindTo(builder403).build();
        ContentLibraryClient client403 = new ContentLibraryClient(
                builder403,
                new ContentServiceProperties(BASE_URL, 1000, 1000)
        );
        UUID id403 = UUID.randomUUID();
        server403.expect(requestTo(BASE_URL + "/api/library/" + id403))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("Forbidden internal error"));

        assertThatThrownBy(() -> client403.fetchLibraryItem(id403, sensitiveJwt))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to retrieve content library item. Please try again later.")
                .hasMessageNotContaining("Forbidden internal error");
        server403.verify();

        // 500 Internal Server Error
        RestClient.Builder builder500 = RestClient.builder();
        MockRestServiceServer server500 = MockRestServiceServer.bindTo(builder500).build();
        ContentLibraryClient client500 = new ContentLibraryClient(
                builder500,
                new ContentServiceProperties(BASE_URL, 1000, 1000)
        );
        UUID id500 = UUID.randomUUID();
        server500.expect(requestTo(BASE_URL + "/api/library/" + id500))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("DB stack trace leak"));

        assertThatThrownBy(() -> client500.fetchLibraryItem(id500, sensitiveJwt))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to retrieve content library item. Please try again later.")
                .hasMessageNotContaining("DB stack trace leak");
        server500.verify();

        // Socket timeout / connection error
        RestClient.Builder builderTimeout = RestClient.builder();
        MockRestServiceServer serverTimeout = MockRestServiceServer.bindTo(builderTimeout).build();
        ContentLibraryClient clientTimeout = new ContentLibraryClient(
                builderTimeout,
                new ContentServiceProperties(BASE_URL, 1000, 1000)
        );
        UUID idTimeout = UUID.randomUUID();
        serverTimeout.expect(requestTo(BASE_URL + "/api/library/" + idTimeout))
                .andRespond(req -> {
                    throw new ResourceAccessException("I/O error", new SocketTimeoutException("Read timed out"));
                });

        assertThatThrownBy(() -> clientTimeout.fetchLibraryItem(idTimeout, sensitiveJwt))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to retrieve content library item. Please try again later.")
                .hasMessageNotContaining("Read timed out")
                .hasMessageNotContaining(BASE_URL);
        serverTimeout.verify();
    }
}
