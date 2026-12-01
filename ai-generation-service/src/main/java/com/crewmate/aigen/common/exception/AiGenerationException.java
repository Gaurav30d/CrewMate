package com.crewmate.aigen.common.exception;

/**
 * Thrown when an AI generation request fails or produces an unusable provider response.
 */
public class AiGenerationException extends RuntimeException {

    public AiGenerationException(String message) {
        super(message);
    }

    public AiGenerationException(String message, Throwable cause) {
        super(message, cause);
    }
}
