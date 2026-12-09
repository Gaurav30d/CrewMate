package com.crewmate.notification.service;

import com.crewmate.notification.config.AuthClientProperties;
import com.crewmate.notification.exception.PermanentEmailFailureException;
import com.crewmate.notification.exception.TransientEmailFailureException;
import org.junit.jupiter.api.Test;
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

class AuthUserEmailClientTest {

    private static final String SECRET = "test-internal-secret-at-least-32-bytes";

    @Test
    void fetchesAndValidatesUserEmailWithInternalSecretHeader() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AuthUserEmailClient client = new AuthUserEmailClient(
                builder,
                new AuthClientProperties("http://localhost:8080", SECRET, 1000, 1000)
        );

        UUID userId = UUID.randomUUID();
        server.expect(requestTo("http://localhost:8080/api/internal/users/" + userId + "/email"))
                .andExpect(req -> {
                    assertThat(req.getMethod()).isEqualTo(HttpMethod.GET);
                    assertThat(req.getHeaders().getFirst(AuthUserEmailClient.INTERNAL_SECRET_HEADER)).isEqualTo(SECRET);
                })
                .andRespond(withSuccess(
                        """
                        {"userId":"%s","email":"  creator@example.com  "}
                        """.formatted(userId),
                        MediaType.APPLICATION_JSON
                ));

        String email = client.fetchUserEmail(userId);

        assertThat(email).isEqualTo("creator@example.com");
        server.verify();
    }

    @Test
    void mapsNotFoundAndInvalidEmailToPermanentFailure() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AuthUserEmailClient client = new AuthUserEmailClient(
                builder,
                new AuthClientProperties("http://localhost:8080", SECRET, 1000, 1000)
        );

        UUID missingUserId = UUID.randomUUID();
        UUID badEmailUserId = UUID.randomUUID();

        server.expect(requestTo("http://localhost:8080/api/internal/users/" + missingUserId + "/email"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo("http://localhost:8080/api/internal/users/" + badEmailUserId + "/email"))
                .andRespond(withSuccess(
                        """
                        {"userId":"%s","email":"invalid-email"}
                        """.formatted(badEmailUserId),
                        MediaType.APPLICATION_JSON
                ));

        assertThatThrownBy(() -> client.fetchUserEmail(missingUserId))
                .isInstanceOf(PermanentEmailFailureException.class)
                .hasMessageContaining("404");

        assertThatThrownBy(() -> client.fetchUserEmail(badEmailUserId))
                .isInstanceOf(PermanentEmailFailureException.class)
                .hasMessageContaining("invalid email");

        server.verify();
    }

    @Test
    void mapsServerErrorTimeoutAndMissingSecretToTransientFailure() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AuthUserEmailClient client = new AuthUserEmailClient(
                builder,
                new AuthClientProperties("http://localhost:8080", SECRET, 1000, 1000)
        );

        UUID userId = UUID.randomUUID();
        server.expect(requestTo("http://localhost:8080/api/internal/users/" + userId + "/email"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo("http://localhost:8080/api/internal/users/" + userId + "/email"))
                .andRespond(request -> {
                    throw new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout"));
                });

        assertThatThrownBy(() -> client.fetchUserEmail(userId))
                .isInstanceOf(TransientEmailFailureException.class)
                .hasMessageContaining("503");

        assertThatThrownBy(() -> client.fetchUserEmail(userId))
                .isInstanceOf(TransientEmailFailureException.class)
                .hasMessageContaining("connection or timeout");

        AuthUserEmailClient unconfigured = new AuthUserEmailClient(
                RestClient.builder(),
                new AuthClientProperties("http://localhost:8080", "   ", 1000, 1000)
        );
        assertThatThrownBy(() -> unconfigured.fetchUserEmail(userId))
                .isInstanceOf(TransientEmailFailureException.class)
                .hasMessageContaining("INTERNAL_SERVICE_SECRET");

        server.verify();
    }
}
