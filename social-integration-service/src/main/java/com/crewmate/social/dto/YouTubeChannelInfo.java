package com.crewmate.social.dto;

/**
 * Channel details retrieved from YouTube Data API v3 for an authorized creator account.
 */
public record YouTubeChannelInfo(
        String channelId,
        String channelName,
        String channelUrl
) {
}
