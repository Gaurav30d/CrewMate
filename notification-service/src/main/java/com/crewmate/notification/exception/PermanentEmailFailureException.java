package com.crewmate.notification.exception;

/**
 * Indicates a non-retryable failure during email delivery (such as missing user or invalid address).
 */
public class PermanentEmailFailureException extends RuntimeException {

    public PermanentEmailFailureException(String message) {
        super(message);
    }

    public PermanentEmailFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
