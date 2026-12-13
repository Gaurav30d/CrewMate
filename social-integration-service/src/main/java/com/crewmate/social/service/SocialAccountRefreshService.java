package com.crewmate.social.service;

import com.crewmate.social.dto.SocialAccountResponse;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.entity.SocialAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Orchestrates YouTube account refresh requests using stored encrypted OAuth credentials.
 */
@Service
public class SocialAccountRefreshService {

    private static final Logger log = LoggerFactory.getLogger(SocialAccountRefreshService.class);

    private final SocialAccountService socialAccountService;
    private final YouTubeAccessTokenResolver tokenResolver;
    private final YouTubeChannelClient youTubeChannelClient;

    public SocialAccountRefreshService(
            SocialAccountService socialAccountService,
            YouTubeAccessTokenResolver tokenResolver,
            YouTubeChannelClient youTubeChannelClient
    ) {
        this.socialAccountService = socialAccountService;
        this.tokenResolver = tokenResolver;
        this.youTubeChannelClient = youTubeChannelClient;
    }

    /**
     * Refreshes YouTube channel metadata for an authenticated user's connected account,
     * refreshing an expired or revoked access token via {@link YouTubeAccessTokenResolver} when needed.
     */
    public SocialAccountResponse refreshAccount(UUID userId, UUID accountId) {
        SocialAccount account = socialAccountService.getOwnedAccount(userId, accountId);
        YouTubeChannelInfo channelInfo = tokenResolver.executeWithValidAccessToken(
                account,
                youTubeChannelClient::fetchAuthenticatedChannelForRefresh
        );
        log.info("Refreshed YouTube account details accountId={} userId={}", accountId, userId);
        return socialAccountService.updateRefreshedChannelDetails(userId, accountId, channelInfo);
    }
}
