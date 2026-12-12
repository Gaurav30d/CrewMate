package com.crewmate.social.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Cryptographic utilities for OAuth 2.0 state generation, constant-time hash comparison,
 * and RFC 7636 PKCE S256 verifier/challenge derivation.
 */
public final class PkceUtils {

    private static final int STATE_NUM_BYTES = 32;
    private static final int CODE_VERIFIER_NUM_BYTES = 48;
    private static final int MIN_CODE_VERIFIER_LENGTH = 43;
    private static final int MAX_CODE_VERIFIER_LENGTH = 128;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PkceUtils() {
    }

    /**
     * Generates a 256-bit cryptographically random URL-safe OAuth state string.
     */
    public static String generateState() {
        byte[] bytes = new byte[STATE_NUM_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Generates a cryptographically random PKCE code verifier (RFC 7636) with 384 bits of entropy.
     */
    public static String generateCodeVerifier() {
        byte[] bytes = new byte[CODE_VERIFIER_NUM_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Derives the RFC 7636 {@code S256} code challenge: {@code BASE64URL(SHA-256(ASCII(codeVerifier)))}.
     */
    public static String deriveCodeChallenge(String codeVerifier) {
        if (codeVerifier == null
                || codeVerifier.length() < MIN_CODE_VERIFIER_LENGTH
                || codeVerifier.length() > MAX_CODE_VERIFIER_LENGTH) {
            throw new IllegalArgumentException(
                    "PKCE code verifier must be between 43 and 128 characters"
            );
        }
        byte[] digest = sha256(codeVerifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    /**
     * Computes a SHA-256 hex digest of raw OAuth state for persistent storage without exposing raw state.
     */
    public static String hashState(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            throw new IllegalArgumentException("OAuth state must not be null or blank");
        }
        byte[] digest = sha256(rawState.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }

    /**
     * Compares two strings in constant time to prevent timing side-channel attacks on hash validation.
     */
    public static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
        }
    }
}
