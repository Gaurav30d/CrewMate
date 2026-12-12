package com.crewmate.social.exception;

import org.springframework.http.HttpStatus;

/**
 * Sanitized exception thrown when an OAuth callback or upstream provider exchange fails.
 */
public class OAuthCallbackException extends RuntimeException {

    private final HttpStatus status;

    public OAuthCallbackException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public OAuthCallbackException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
