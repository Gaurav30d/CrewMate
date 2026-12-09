package com.crewmate.notification.exception;

/**
 * Thrown when an inbound Kafka task reminder event fails contract or validation checks.
 */
public class InvalidTaskReminderEventException extends RuntimeException {

    public InvalidTaskReminderEventException(String message) {
        super(message);
    }
}
