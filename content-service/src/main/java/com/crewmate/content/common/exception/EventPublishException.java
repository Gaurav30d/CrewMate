package com.crewmate.content.common.exception;

/**
 * Thrown when an asynchronous domain event cannot be submitted to Kafka.
 */
public class EventPublishException extends RuntimeException {

    public EventPublishException(String message, Throwable cause) {
        super(message, cause);
    }
}
