package com.crewmate.social.exception;

/**
 * Exception thrown when a requested resource does not exist or is not accessible to the caller.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
