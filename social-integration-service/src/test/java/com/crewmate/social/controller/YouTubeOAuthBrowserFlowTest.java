package com.crewmate.social.controller;

import com.crewmate.social.config.OAuthResultProperties;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.service.YouTubeOAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "crewmate.oauth.result.redirect-uri=" + YouTubeOAuthBrowserFlowTest.RESULT_PAGE)
class YouTubeOAuthBrowserFlowTest {

    static final String RESULT_PAGE = "http://localhost:5173/app/settings";
    private static final String URL_PATH = "/api/integrations/youtube/oauth/authorization-url";
    private static final String CALLBACK_PATH = "/api/integrations/youtube/oauth/callback";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private YouTubeOAuthService youTubeOAuthService;

    @Test
    void returnsAuthorizationUrlForTheTokenSubject() throws Exception {
        UUID userId = UUID.randomUUID();
        String googleUrl = "https://accounts.google.com/o/oauth2/v2/auth?state=abc";
        when(youTubeOAuthService.initiateAuthorization(userId)).thenReturn(URI.create(googleUrl));

        mockMvc.perform(post(URL_PATH).with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.authorizationUrl").value(googleUrl));
    }

    @Test
    void authorizationUrlRequiresAuthentication() throws Exception {
        mockMvc.perform(post(URL_PATH)).andExpect(status().isUnauthorized());
        verifyNoInteractions(youTubeOAuthService);
    }

    @Test
    void successfulCallbackReturnsToTheFrontendWithoutSecrets() throws Exception {
        mockMvc.perform(get(CALLBACK_PATH).queryParam("code", "secret-code").queryParam("state", "secret-state"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", RESULT_PAGE + "?youtube=connected"));
    }

    @Test
    void deniedAndFailedCallbacksReturnOnlyAFixedResult() throws Exception {
        when(youTubeOAuthService.handleCallback(any(), any(), any()))
                .thenThrow(new OAuthCallbackException(HttpStatus.BAD_REQUEST, "internal detail"));

        mockMvc.perform(get(CALLBACK_PATH).queryParam("error", "access_denied").queryParam("state", "s"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", RESULT_PAGE + "?youtube=denied"));
        mockMvc.perform(get(CALLBACK_PATH).queryParam("code", "c").queryParam("state", "expired"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", RESULT_PAGE + "?youtube=failed"));
    }

    @Test
    void rejectsNonHttpResultPages() {
        assertThatThrownBy(() -> new OAuthResultProperties("javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OAuthResultProperties("/app/settings"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
