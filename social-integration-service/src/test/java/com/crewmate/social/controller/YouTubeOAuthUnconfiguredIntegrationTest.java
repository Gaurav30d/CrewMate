package com.crewmate.social.controller;

import com.crewmate.social.config.GoogleOAuthConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "crewmate.oauth.google.client-id=",
        "crewmate.oauth.google.client-secret=",
        "crewmate.oauth.google.redirect-uri=http://localhost:8090/api/integrations/youtube/oauth/callback",
        "crewmate.oauth.result.redirect-uri="
})
class YouTubeOAuthUnconfiguredIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void serviceStartsWithoutGoogleOAuthCredentialsAndReturns503ForYouTubeConnectionRequests() throws Exception {
        String userId = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/integrations/youtube/oauth/authorization-url")
                        .with(jwt().jwt(token -> token.subject(userId))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value(GoogleOAuthConfig.OAUTH_UNCONFIGURED_MESSAGE));

        mockMvc.perform(get("/api/integrations/youtube/oauth/authorize")
                        .with(jwt().jwt(token -> token.subject(userId))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value(GoogleOAuthConfig.OAUTH_UNCONFIGURED_MESSAGE));

        mockMvc.perform(get("/api/integrations/youtube/oauth/callback")
                        .queryParam("code", "some-code")
                        .queryParam("state", "some-state"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value(GoogleOAuthConfig.OAUTH_UNCONFIGURED_MESSAGE));

        mockMvc.perform(get("/api/integrations/accounts")
                        .with(jwt().jwt(token -> token.subject(userId))))
                .andExpect(status().isOk());
    }
}
