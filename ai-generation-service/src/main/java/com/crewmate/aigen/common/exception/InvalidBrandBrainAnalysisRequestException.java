package com.crewmate.aigen.common.exception;

/**
 * Thrown when a Brand Brain analysis request fails domain or precondition validation
 * (e.g., unsupported platform or zero eligible YouTube videos).
 */
public class InvalidBrandBrainAnalysisRequestException extends RuntimeException {

    public InvalidBrandBrainAnalysisRequestException(String message) {
        super(message);
    }
}
