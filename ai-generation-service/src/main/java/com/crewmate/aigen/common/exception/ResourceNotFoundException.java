package com.crewmate.aigen.common.exception;

/**
 * Exception thrown when a requested downstream resource does not exist or is inaccessible to the caller.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
