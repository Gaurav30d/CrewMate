package com.crewmate.social.exception;

/**
 * Exception indicating stored OAuth authorization has expired or been revoked upstream
 * and the user must reconnect their account.
 */
public class GoogleAuthorizationRevokedException extends RuntimeException {

    public static final String DEFAULT_MESSAGE =
            "YouTube authorization has expired or been revoked. Please reconnect your account.";

    public GoogleAuthorizationRevokedException() {
        super(DEFAULT_MESSAGE);
    }

    public GoogleAuthorizationRevokedException(Throwable cause) {
        super(DEFAULT_MESSAGE, cause);
    }
}
