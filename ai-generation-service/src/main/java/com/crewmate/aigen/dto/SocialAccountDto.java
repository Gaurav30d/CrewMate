package com.crewmate.aigen.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Connected social account metadata retrieved from Social Integration Service
 * ({@code GET /api/integrations/accounts/{accountId}}).
 */
public record SocialAccountDto(
        UUID accountId,
        String platform,
        String externalAccountId,
        String externalAccountName,
        String externalAccountUrl,
        String connectionStatus,
        List<String> grantedScopes,
        Instant tokenExpiresAt,
        Instant createdAt,
        Instant updatedAt
) {
}
