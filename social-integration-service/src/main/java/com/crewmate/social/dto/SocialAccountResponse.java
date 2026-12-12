package com.crewmate.social.dto;

import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Safe public view of a connected social media account returned to the creator dashboard.
 * Excludes {@code userId}, encrypted tokens, raw tokens, and all OAuth client secrets.
 */
public record SocialAccountResponse(
        UUID accountId,
        SocialPlatform platform,
        String externalAccountId,
        String externalAccountName,
        String externalAccountUrl,
        SocialConnectionStatus connectionStatus,
        List<String> grantedScopes,
        Instant tokenExpiresAt,
        Instant createdAt,
        Instant updatedAt
) {
}
