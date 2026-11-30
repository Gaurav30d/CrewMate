package com.crewmate.userbrand.common.exception;

/**
 * Thrown when a requested resource does not exist for the authenticated user.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}