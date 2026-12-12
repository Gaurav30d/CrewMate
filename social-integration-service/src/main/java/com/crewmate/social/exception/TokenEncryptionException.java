package com.crewmate.social.exception;

/**
 * Exception thrown when encrypting or decrypting sensitive OAuth token material fails.
 */
public class TokenEncryptionException extends RuntimeException {

    public TokenEncryptionException(String message) {
        super(message);
    }

    public TokenEncryptionException(String message, Throwable cause) {
        super(message, cause);
    }
}
