package com.crewmate.gateway;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real gateway against stub HTTP services, so routing, header handling and failure mapping
 * are exercised over actual sockets.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "crewmate.jwt.secret=" + ApiGatewayIntegrationTest.SECRET,
                "crewmate.jwt.issuer=" + ApiGatewayIntegrationTest.ISSUER,
                "crewmate.cors.allowed-origins=http://localhost:5173",
                "spring.http.clients.read-timeout=1s"
        }
)
class ApiGatewayIntegrationTest {

    static final String SECRET = "test-only-crewmate-jwt-secret-key-at-least-32-bytes";
    static final String ISSUER = "crewmate-auth-service";

    private static final List<ReceivedRequest> RECEIVED = new CopyOnWriteArrayList<>();
    private static final Map<String, HttpServer> STUBS = new ConcurrentHashMap<>();

    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void downstreamServices(DynamicPropertyRegistry registry) {
        registerStub(registry, "AUTH_SERVICE_BASE_URL", "auth");
        registerStub(registry, "USER_BRAND_SERVICE_BASE_URL", "user-brand");
        registerStub(registry, "CONTENT_SERVICE_BASE_URL", "content");
        registerStub(registry, "AI_GENERATION_SERVICE_BASE_URL", "ai");
        registerStub(registry, "SOCIAL_SERVICE_BASE_URL", "social");
        // Nothing listens on this port, which simulates a stopped service.
        registry.add("NOTIFICATION_SERVICE_BASE_URL", () -> "http://localhost:" + unusedPort());
    }

    @AfterAll
    static void stopStubs() {
        STUBS.values().forEach(server -> server.stop(0));
    }

    @BeforeEach
    void reset() {
        RECEIVED.clear();
    }

    @ParameterizedTest
    @CsvSource({
            "GET,/api/auth/me,auth",
            "GET,/api/profiles/me,user-brand",
            "GET,/api/brand-brain,user-brand",
            "PATCH,/api/brand-brain/items/1,user-brand",
            "GET,/api/ideas?page=0&size=5,content",
            "PUT,/api/library/repurposed/1,content",
            "PATCH,/api/calendar/1/status,content",
            "DELETE,/api/tasks/1,content",
            "POST,/api/generations/ideas,ai",
            "GET,/api/integrations/accounts,social"
    })
    void routesAuthenticatedRequestsToTheOwningService(String method, String path, String service) throws Exception {
        String token = validToken();

        HttpResponse<String> response = send(method, path, "Authorization", "Bearer " + token);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(RECEIVED).singleElement().satisfies(received -> {
            assertThat(received.service()).isEqualTo(service);
            assertThat(received.method()).isEqualTo(method);
            assertThat(received.uri()).isEqualTo(path);
            // Services re-validate the original token, so it must arrive unchanged.
            assertThat(received.header("Authorization")).isEqualTo("Bearer " + token);
        });
    }

    @ParameterizedTest
    @CsvSource({
            "POST,/api/auth/register,auth",
            "POST,/api/auth/login,auth",
            "GET,/api/integrations/youtube/oauth/callback?state=s&code=c,social"
    })
    void publicEndpointsAreReachableWithoutToken(String method, String path, String service) throws Exception {
        assertThat(send(method, path).statusCode()).isEqualTo(200);
        assertThat(RECEIVED).singleElement().satisfies(received -> {
            assertThat(received.service()).isEqualTo(service);
            assertThat(received.uri()).isEqualTo(path);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/auth/me",
            "/api/profiles/me",
            "/api/ideas",
            "/api/integrations/accounts",
            "/api/integrations/youtube/oauth/authorize"
    })
    void missingTokenIsRejectedBeforeReachingAnyService(String path) throws Exception {
        assertUnauthorized(send("GET", path));
    }

    @Test
    void invalidTokensAreRejected() throws Exception {
        Instant future = Instant.now().plusSeconds(300);
        List<String> invalidTokens = List.of(
                "not-a-jwt",
                token("another-secret-that-is-also-at-least-32-bytes", ISSUER, future),
                token(SECRET, "someone-else", future),
                token(SECRET, ISSUER, Instant.now().minusSeconds(3600))
        );
        for (String invalid : invalidTokens) {
            assertUnauthorized(send("GET", "/api/ideas", "Authorization", "Bearer " + invalid));
        }
    }

    @Test
    void spoofedTrustHeadersNeverReachServices() throws Exception {
        send("GET", "/api/brand-brain",
                "Authorization", "Bearer " + validToken(),
                "X-Internal-Secret", "guess",
                "x-delegated-user-id", UUID.randomUUID().toString(),
                "X-User-Id", UUID.randomUUID().toString(),
                "X-Request-Id", "kept");

        assertThat(RECEIVED).singleElement().satisfies(received -> {
            assertThat(received.header("X-Internal-Secret")).isNull();
            assertThat(received.header("X-Delegated-User-Id")).isNull();
            assertThat(received.header("X-User-Id")).isNull();
            assertThat(received.header("X-Request-Id")).isEqualTo("kept");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/internal/users/1/email",
            "/api/internal/brand-brain/users/1/snapshot",
            "/api/auth/%2e%2e/internal/users/1/email",
            "/api/auth/..;/internal/users/1/email",
            "/api//internal/users/1/email"
    })
    void internalEndpointsAreNeverProxied(String path) throws Exception {
        HttpResponse<String> response = send("GET", path,
                "Authorization", "Bearer " + validToken(),
                "X-Internal-Secret", "guess");

        assertThat(response.statusCode()).isBetween(400, 499);
        assertThat(RECEIVED).isEmpty();
    }

    @Test
    void manualNotificationCreationIsNotRouted() throws Exception {
        assertError(send("POST", "/api/notifications", "Authorization", "Bearer " + validToken()), 404);
    }

    @Test
    void unknownPathReturnsStandardNotFound() throws Exception {
        assertError(send("GET", "/api/unknown", "Authorization", "Bearer " + validToken()), 404);
    }

    @Test
    void serviceErrorsPassThroughUnchanged() throws Exception {
        for (int status : new int[]{400, 401, 403, 404, 409, 500, 503}) {
            HttpResponse<String> response = send("GET", "/api/ideas/status/" + status,
                    "Authorization", "Bearer " + validToken());
            assertThat(response.statusCode()).isEqualTo(status);
            assertThat(response.body()).isEqualTo("{\"from\":\"content\"}");
        }
    }

    @Test
    void redirectsAreReturnedToTheCallerInsteadOfFollowed() throws Exception {
        HttpResponse<String> response = send("GET", "/api/ideas/status/302", "Authorization", "Bearer " + validToken());

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(RECEIVED).hasSize(1);
    }

    @Test
    void stoppedServiceReturnsServiceUnavailable() throws Exception {
        assertError(send("GET", "/api/notifications", "Authorization", "Bearer " + validToken()), 503);
    }

    @Test
    void slowServiceReturnsGatewayTimeout() throws Exception {
        assertError(send("GET", "/api/ideas/slow", "Authorization", "Bearer " + validToken()), 504);
    }

    @Test
    void corsPreflightAllowsOnlyConfiguredOrigins() throws Exception {
        HttpResponse<String> allowed = preflight("http://localhost:5173");
        assertThat(allowed.statusCode()).isEqualTo(200);
        assertThat(allowed.headers().firstValue("Access-Control-Allow-Origin")).contains("http://localhost:5173");

        HttpResponse<String> denied = preflight("https://evil.example");
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(denied.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
        assertThat(RECEIVED).isEmpty();
    }

    @Test
    void onlyHealthIsExposedByActuator() throws Exception {
        assertThat(send("GET", "/actuator/health").statusCode()).isEqualTo(200);
        assertThat(send("GET", "/actuator/health/readiness").statusCode()).isEqualTo(200);
        assertThat(send("GET", "/actuator/env", "Authorization", "Bearer " + validToken()).statusCode()).isEqualTo(404);
    }

    private void assertUnauthorized(HttpResponse<String> response) {
        assertError(response, 401);
        assertThat(RECEIVED).isEmpty();
    }

    private static void assertError(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.body())
                .contains("\"status\":" + status, "\"timestamp\"", "\"error\"", "\"message\"", "\"path\"")
                .doesNotContain("Exception", "localhost");
    }

    private HttpResponse<String> preflight(String origin) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/ideas"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "PATCH")
                .header("Access-Control-Request-Headers", "authorization,content-type")
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> send(String method, String path, String... headers) throws Exception {
        boolean hasBody = !method.equals("GET") && !method.equals("DELETE");
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, hasBody
                        ? HttpRequest.BodyPublishers.ofString("{\"title\":\"x\"}")
                        : HttpRequest.BodyPublishers.noBody());
        if (hasBody) {
            builder.header("Content-Type", "application/json");
        }
        if (headers.length > 0) {
            builder.headers(headers);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String validToken() throws Exception {
        return token(SECRET, ISSUER, Instant.now().plusSeconds(300));
    }

    private static String token(String secret, String issuer, Instant expiresAt) throws Exception {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader(JWSAlgorithm.HS256),
                new JWTClaimsSet.Builder()
                        .subject(UUID.randomUUID().toString())
                        .issuer(issuer)
                        .issueTime(Date.from(expiresAt.minusSeconds(900)))
                        .expirationTime(Date.from(expiresAt))
                        .build()
        );
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }

    private static void registerStub(DynamicPropertyRegistry registry, String property, String service) {
        HttpServer server = STUBS.computeIfAbsent(service, ApiGatewayIntegrationTest::startStub);
        registry.add(property, () -> "http://localhost:" + server.getAddress().getPort());
    }

    private static HttpServer startStub(String service) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable);
                thread.setDaemon(true);
                return thread;
            }));
            server.createContext("/", exchange -> {
                String uri = exchange.getRequestURI().toString();
                exchange.getRequestBody().readAllBytes();
                Map<String, String> headers = new ConcurrentHashMap<>();
                exchange.getRequestHeaders().forEach((name, values) ->
                        headers.put(name.toLowerCase(), String.join(",", values)));
                RECEIVED.add(new ReceivedRequest(service, exchange.getRequestMethod(), uri, headers));

                if (uri.endsWith("/slow")) {
                    sleep(3000);
                }
                int status = uri.contains("/status/") ? Integer.parseInt(uri.substring(uri.lastIndexOf('/') + 1)) : 200;
                if (status == 302) {
                    exchange.getResponseHeaders().add("Location", "/api/ideas/elsewhere");
                }
                byte[] body = ("{\"from\":\"" + service + "\"}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static int unusedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private record ReceivedRequest(String service, String method, String uri, Map<String, String> headers) {

        String header(String name) {
            return headers.get(name.toLowerCase());
        }
    }
}
