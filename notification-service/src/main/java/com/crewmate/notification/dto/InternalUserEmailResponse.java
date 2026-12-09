package com.crewmate.notification.dto;

import java.util.UUID;

/**
 * Response contract returned by Auth Service's internal email lookup endpoint.
 */
public record InternalUserEmailResponse(
        UUID userId,
        String email
) {
}
