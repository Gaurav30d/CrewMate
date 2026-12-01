package com.crewmate.content.common.exception;

/**
 * Thrown when a requested resource does not exist or does not belong to the authenticated user.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
