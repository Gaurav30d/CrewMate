package com.crewmate.social.exception;

import org.springframework.http.HttpStatus;

/**
 * Sanitized exception thrown when social integration operations fail against upstream providers or state rules.
 */
public class SocialIntegrationException extends RuntimeException {

    private final HttpStatus status;

    public SocialIntegrationException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public SocialIntegrationException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
