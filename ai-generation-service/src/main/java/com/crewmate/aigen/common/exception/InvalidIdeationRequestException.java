package com.crewmate.aigen.common.exception;

/**
 * Thrown when an ideation request fails domain or precondition validation
 * (for example, missing all creator context inputs or requesting invalid bounds).
 */
public class InvalidIdeationRequestException extends RuntimeException {

    public InvalidIdeationRequestException(String message) {
        super(message);
    }
}
