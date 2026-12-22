package com.crewmate.aigen.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Drives the real Spring AI Gemini stack against a local stub to prove model selection, the call
 * timeout and the bounded retry policy.
 */
@SpringBootTest(properties = {
        "spring.ai.model.chat=google-genai",
        "spring.ai.google.genai.api-key=test-only-key",
        "crewmate.gemini.timeout=3s"
})
@ActiveProfiles("test")
class GeminiClientConfigTest {

    private static final List<String> REQUESTS = new CopyOnWriteArrayList<>();
    private static HttpServer server;
    private static volatile Mode mode;

    private enum Mode { SUCCESS, SERVER_ERROR, HANG }

    @Autowired
    private ChatClient chatClient;

    @DynamicPropertySource
    static void stubGemini(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", exchange -> {
            REQUESTS.add(exchange.getRequestURI().getPath());
            exchange.getRequestBody().readAllBytes();
            if (mode == Mode.HANG) {
                try {
                    Thread.sleep(20_000);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] body = (mode == Mode.SERVER_ERROR
                    ? "{\"error\":{\"code\":503,\"message\":\"overloaded\",\"status\":\"UNAVAILABLE\"}}"
                    : "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":\"hello\"}]},"
                    + "\"finishReason\":\"STOP\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(mode == Mode.SERVER_ERROR ? 503 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        registry.add("crewmate.gemini.base-url", () -> "http://localhost:" + server.getAddress().getPort());
    }

    @AfterAll
    static void stopStub() {
        server.stop(0);
    }

    @BeforeEach
    void reset() {
        REQUESTS.clear();
    }

    @Test
    void usesConfiguredModel() {
        mode = Mode.SUCCESS;

        assertThat(chatClient.prompt().user("hi").call().content()).isEqualTo("hello");
        assertThat(REQUESTS).singleElement().asString().endsWith("/models/gemini-3.5-flash-lite:generateContent");
    }

    @Test
    void hangingProviderFailsWithinTheConfiguredBudget() {
        mode = Mode.HANG;

        assertTimeoutPreemptively(Duration.ofSeconds(8), () ->
                assertThatThrownBy(() -> chatClient.prompt().user("hi").call().content())
                        .isInstanceOf(RuntimeException.class));
        assertThat(REQUESTS).hasSize(1);
    }

    @Test
    void serverErrorsAreRetriedOnce() {
        mode = Mode.SERVER_ERROR;

        assertThatThrownBy(() -> chatClient.prompt().user("hi").call().content())
                .isInstanceOf(RuntimeException.class);
        assertThat(REQUESTS).hasSize(2);
    }
}
