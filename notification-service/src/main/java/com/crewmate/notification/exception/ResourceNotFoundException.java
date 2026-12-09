package com.crewmate.notification.exception;

/**
 * Thrown when a requested notification does not exist or does not belong to the authenticated user.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
