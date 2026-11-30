package com.crewmate.userbrand.common.response;

import java.time.Instant;

/**
 * Standard error payload returned by the API when a request fails.
 */
public record ApiErrorResponse(
                Instant timestamp,
                int status,
                String error,
                String message,
                String path) {
}
