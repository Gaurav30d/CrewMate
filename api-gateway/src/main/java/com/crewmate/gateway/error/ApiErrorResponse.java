package com.crewmate.gateway.error;

import java.time.Instant;

/**
 * Standard error payload, identical in shape to the one returned by every CrewMate service.
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path
) {
}
