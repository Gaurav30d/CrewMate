package com.crewmate.social.service;

import com.crewmate.social.config.GoogleApiProperties;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.exception.SocialIntegrationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;

/**
 * Retrieves the authenticated creator's YouTube channel profile from YouTube Data API v3.
 */
@Service
public class YouTubeChannelClient {

    private static final Logger log = LoggerFactory.getLogger(YouTubeChannelClient.class);
    private static final String SAFE_CHANNEL_ERROR_MESSAGE =
            "Failed to retrieve YouTube channel information";
    private static final String SAFE_REFRESH_CHANNEL_ERROR_MESSAGE =
            "Failed to refresh YouTube account details";

    private final RestClient restClient;

    @Autowired
    public YouTubeChannelClient(GoogleApiProperties apiProperties) {
        this(createConfiguredRestClient(apiProperties));
    }

    /**
     * Test constructor allowing {@link RestClient.Builder} to bind to {@code MockRestServiceServer}.
     */
    public YouTubeChannelClient(RestClient.Builder restClientBuilder, GoogleApiProperties apiProperties) {
        this(restClientBuilder.baseUrl(apiProperties.resolvedYoutubeApiBaseUrl()).build());
    }

    private YouTubeChannelClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Fetches the authenticated user's primary YouTube channel ID, title, and canonical URL
     * during initial OAuth connection.
     */
    public YouTubeChannelInfo fetchAuthenticatedChannel(String accessToken) {
        return executeFetch(accessToken, false, SAFE_CHANNEL_ERROR_MESSAGE);
    }

    /**
     * Fetches the latest YouTube channel details for an already-connected account,
     * distinguishing HTTP 401 unauthorized responses so the caller can trigger a token refresh.
     */
    public YouTubeChannelInfo fetchAuthenticatedChannelForRefresh(String accessToken) {
        return executeFetch(accessToken, true, SAFE_REFRESH_CHANNEL_ERROR_MESSAGE);
    }

    private YouTubeChannelInfo executeFetch(
            String accessToken,
            boolean refreshFlow,
            String safeFailureMessage
    ) {
        if (accessToken == null || accessToken.isBlank()) {
            if (refreshFlow) {
                throw new GoogleAuthorizationRevokedException();
            }
            throw new OAuthCallbackException(HttpStatus.BAD_GATEWAY, safeFailureMessage);
        }

        try {
            YouTubeChannelsResponse response = restClient.get()
                    .uri("/youtube/v3/channels?part=snippet&mine=true")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(YouTubeChannelsResponse.class);

            if (response == null || response.items() == null) {
                log.warn("YouTube channels endpoint returned null response payload");
                throw buildFailure(refreshFlow, HttpStatus.BAD_GATEWAY, safeFailureMessage, null);
            }

            if (response.items().isEmpty()) {
                throw buildFailure(
                        refreshFlow,
                        HttpStatus.BAD_REQUEST,
                        "No YouTube channel found for the authorized Google account",
                        null
                );
            }

            ChannelItem primaryChannel = response.items().get(0);
            if (primaryChannel == null
                    || primaryChannel.id() == null
                    || primaryChannel.id().isBlank()
                    || primaryChannel.snippet() == null
                    || primaryChannel.snippet().title() == null
                    || primaryChannel.snippet().title().isBlank()) {
                log.warn("YouTube channels endpoint returned incomplete channel metadata");
                throw buildFailure(refreshFlow, HttpStatus.BAD_GATEWAY, safeFailureMessage, null);
            }

            String channelId = primaryChannel.id().trim();
            String channelName = primaryChannel.snippet().title().trim();
            String channelUrl = "https://www.youtube.com/channel/" + channelId;
            return new YouTubeChannelInfo(channelId, channelName, channelUrl);
        } catch (OAuthCallbackException | SocialIntegrationException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            log.warn("YouTube channels endpoint returned HTTP error status={} refreshFlow={}",
                    statusCode, refreshFlow);
            if (refreshFlow && statusCode == 401) {
                throw new GoogleAuthorizationRevokedException(ex);
            }
            throw buildFailure(refreshFlow, HttpStatus.BAD_GATEWAY, safeFailureMessage, ex);
        } catch (ResourceAccessException ex) {
            log.warn("YouTube channels endpoint connection or timeout error exceptionType={}",
                    ex.getClass().getSimpleName());
            throw buildFailure(refreshFlow, HttpStatus.BAD_GATEWAY, safeFailureMessage, ex);
        } catch (RestClientException ex) {
            log.warn("YouTube channels endpoint client error exceptionType={}", ex.getClass().getSimpleName());
            throw buildFailure(refreshFlow, HttpStatus.BAD_GATEWAY, safeFailureMessage, ex);
        }
    }

    private RuntimeException buildFailure(
            boolean refreshFlow,
            HttpStatus status,
            String message,
            Throwable cause
    ) {
        if (refreshFlow) {
            return new SocialIntegrationException(status, message, cause);
        }
        return new OAuthCallbackException(status, message, cause);
    }

    private static RestClient createConfiguredRestClient(GoogleApiProperties apiProperties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(apiProperties.resolvedConnectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(apiProperties.resolvedReadTimeoutMs()));
        return RestClient.builder()
                .baseUrl(apiProperties.resolvedYoutubeApiBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    private record YouTubeChannelsResponse(List<ChannelItem> items) {
    }

    private record ChannelItem(String id, ChannelSnippet snippet) {
    }

    private record ChannelSnippet(String title) {
    }
}
