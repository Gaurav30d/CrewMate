package com.crewmate.aigen.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an AI generation or upstream service request fails or produces an unusable response.
 */
public class AiGenerationException extends RuntimeException {

    private final HttpStatus status;

    public AiGenerationException(String message) {
        this(HttpStatus.BAD_GATEWAY, message, null);
    }

    public AiGenerationException(String message, Throwable cause) {
        this(HttpStatus.BAD_GATEWAY, message, cause);
    }

    public AiGenerationException(HttpStatus status, String message) {
        this(status, message, null);
    }

    public AiGenerationException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status != null ? status : HttpStatus.BAD_GATEWAY;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
