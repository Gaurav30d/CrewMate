package com.crewmate.aigen.common.exception;

/**
 * Thrown when client-supplied analytics request inputs (such as month, date range, or sample size)
 * fail domain validation prior to upstream requests.
 */
public class InvalidAnalyticsRequestException extends RuntimeException {

    public InvalidAnalyticsRequestException(String message) {
        super(message);
    }
}
