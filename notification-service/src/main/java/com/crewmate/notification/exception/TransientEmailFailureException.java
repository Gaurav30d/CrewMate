package com.crewmate.notification.exception;

/**
 * Indicates a temporary failure during email lookup or delivery that should be retried with backoff.
 */
public class TransientEmailFailureException extends RuntimeException {

    public TransientEmailFailureException(String message) {
        super(message);
    }

    public TransientEmailFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
