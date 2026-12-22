package com.crewmate.userbrand.common.exception;

/**
 * Thrown when a Brand Brain request violates explicit domain or input validation rules.
 */
public class InvalidBrandBrainRequestException extends RuntimeException {

    public InvalidBrandBrainRequestException(String message) {
        super(message);
    }
}
