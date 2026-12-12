package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.exception.SocialIntegrationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class YouTubeChannelClientTest {

    private MockRestServiceServer mockServer;
    private YouTubeChannelClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        GoogleApiProperties apiProps = new GoogleApiProperties(
                "https://oauth2.googleapis.com/token",
                "https://www.googleapis.com",
                1000,
                1000
        );
        client = new YouTubeChannelClient(builder, apiProps);
    }

    @Test
    void fetchesPrimaryYouTubeChannelDetailsWithBearerToken() {
        mockServer.expect(requestTo("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer ya29.test-token"))
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {
                              "id": "UC1234567890",
                              "snippet": {
                                "title": "CrewMate Tech Studio"
                              }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeChannelInfo info = client.fetchAuthenticatedChannel("ya29.test-token");

        assertThat(info.channelId()).isEqualTo("UC1234567890");
        assertThat(info.channelName()).isEqualTo("CrewMate Tech Studio");
        assertThat(info.channelUrl()).isEqualTo("https://www.youtube.com/channel/UC1234567890");
        mockServer.verify();
    }

    @Test
    void rejectsEmptyChannelListWithBadRequest() {
        mockServer.expect(requestTo("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"))
                .andRespond(withSuccess("""
                        {
                          "items": []
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchAuthenticatedChannel("ya29.test-token"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> {
                    OAuthCallbackException callbackEx = (OAuthCallbackException) ex;
                    assertThat(callbackEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(callbackEx.getMessage()).contains("No YouTube channel found");
                });
        mockServer.verify();
    }

    @Test
    void mapsIncompleteMetadataHttpErrorsAndTimeoutsToSanitizedBadGateway() {
        mockServer.expect(requestTo("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"))
                .andRespond(withSuccess("""
                        {
                          "items": [
                            {
                              "id": "UC123",
                              "snippet": {}
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchAuthenticatedChannel("ya29.secret-token"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> assertThat(((OAuthCallbackException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("invalid credentials ya29.secret-token"));

        assertThatThrownBy(() -> client.fetchAuthenticatedChannel("ya29.secret-token"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> {
                    OAuthCallbackException callbackEx = (OAuthCallbackException) ex;
                    assertThat(callbackEx.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(callbackEx.getMessage()).doesNotContain("ya29.secret-token", "invalid credentials");
                });
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"))
                .andRespond(request -> {
                    throw new ResourceAccessException("Timeout", new SocketTimeoutException("timeout"));
                });

        assertThatThrownBy(() -> client.fetchAuthenticatedChannel("ya29.secret-token"))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> assertThat(((OAuthCallbackException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();
    }

    @Test
    void refreshFetchDistinguishesUnauthorizedVsServerFailure() {
        mockServer.expect(requestTo("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("expired access token"));

        assertThatThrownBy(() -> client.fetchAuthenticatedChannelForRefresh("ya29.expired"))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("google glitch"));

        assertThatThrownBy(() -> client.fetchAuthenticatedChannelForRefresh("ya29.valid"))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
        mockServer.verify();
    }
}
