package com.crewmate.aigen.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * Replaces Spring AI's auto-configured Gemini client with a bounded one. By default the Google SDK
 * never times out and makes five attempts of its own, independently of {@code spring.ai.retry.*}.
 */
@Configuration
@EnableConfigurationProperties(GeminiProperties.class)
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "google-genai", matchIfMissing = true)
public class GeminiClientConfig {

    @Bean
    public Client googleGenAiClient(
            @Value("${spring.ai.google.genai.api-key}") String apiKey,
            GeminiProperties properties
    ) {
        if (!StringUtils.hasText(apiKey)) {
            throw new IllegalStateException("Gemini API key must be configured via GEMINI_API_KEY");
        }
        HttpOptions.Builder httpOptions = HttpOptions.builder()
                .timeout(Math.toIntExact(properties.timeout().toMillis()))
                .retryOptions(HttpRetryOptions.builder().attempts(properties.maxAttempts()).build());
        if (StringUtils.hasText(properties.baseUrl())) {
            httpOptions.baseUrl(properties.baseUrl().trim());
        }
        return Client.builder()
                .apiKey(apiKey)
                .httpOptions(httpOptions.build())
                .build();
    }
}
