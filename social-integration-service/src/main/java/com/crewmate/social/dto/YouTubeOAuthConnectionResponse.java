package com.crewmate.social.dto;

import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;

import java.util.UUID;

/**
 * Safe API response returned after completing a YouTube OAuth connection.
 */
public record YouTubeOAuthConnectionResponse(
        boolean success,
        SocialPlatform platform,
        UUID accountId,
        String channelId,
        String channelName,
        String channelUrl,
        SocialConnectionStatus connectionStatus
) {
}
