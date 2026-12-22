package com.crewmate.userbrand.common.exception;

/**
 * Thrown when creating or editing a Brand Brain attribute conflicts with an existing normalized key.
 */
public class BrandBrainConflictException extends RuntimeException {

    public BrandBrainConflictException(String message) {
        super(message);
    }
}
