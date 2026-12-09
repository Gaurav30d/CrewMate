package com.crewmate.notification.exception;

/**
 * Thrown when delivering an email fails due to SMTP transport or mail configuration errors.
 */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message) {
        super(message);
    }

    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
