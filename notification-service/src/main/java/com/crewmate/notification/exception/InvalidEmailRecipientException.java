package com.crewmate.notification.exception;

/**
 * Thrown when a recipient email address fails validation checks.
 */
public class InvalidEmailRecipientException extends RuntimeException {

    public InvalidEmailRecipientException(String message) {
        super(message);
    }

    public InvalidEmailRecipientException(String message, Throwable cause) {
        super(message, cause);
    }
}
