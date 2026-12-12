package com.crewmate.social.crypto;

import com.crewmate.social.config.TokenEncryptionProperties;
import com.crewmate.social.exception.TokenEncryptionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Encrypts and decrypts OAuth tokens at rest using AES-256-GCM.
 *
 * <p>Ciphertext representation: {@code v1:<base64_iv_12_bytes>:<base64_ciphertext_with_16_byte_gcm_tag>}.
 * Every encryption call uses a fresh random 96-bit IV generated via {@link SecureRandom}.
 */
@Service
@EnableConfigurationProperties(TokenEncryptionProperties.class)
public class TokenEncryptionService {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String FORMAT_VERSION = "v1";
    private static final String DELIMITER = ":";
    private static final int AES_256_KEY_BYTES = 32;
    private static final int IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int GCM_TAG_LENGTH_BYTES = GCM_TAG_LENGTH_BITS / 8;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom;

    @Autowired
    public TokenEncryptionService(TokenEncryptionProperties properties) {
        this(properties != null ? properties.key() : null);
    }

    public TokenEncryptionService(String base64Key) {
        this.secretKey = parseAes256Key(base64Key);
        this.secureRandom = new SecureRandom();
    }

    /**
     * Encrypts a non-blank plaintext token into the versioned {@code v1:<iv>:<ciphertext>} envelope.
     */
    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) {
            throw new IllegalArgumentException("Token value must not be null or blank");
        }

        byte[] iv = new byte[IV_LENGTH_BYTES];
        secureRandom.nextBytes(iv);

        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return FORMAT_VERSION
                    + DELIMITER
                    + Base64.getEncoder().encodeToString(iv)
                    + DELIMITER
                    + Base64.getEncoder().encodeToString(ciphertext);
        } catch (GeneralSecurityException ex) {
            throw new TokenEncryptionException("Failed to encrypt token", ex);
        }
    }

    /**
     * Encrypts an optional token, returning {@code null} when input is {@code null}.
     */
    public String encryptNullable(String plaintext) {
        return plaintext == null ? null : encrypt(plaintext);
    }

    /**
     * Decrypts a {@code v1:<iv>:<ciphertext>} envelope and verifies the GCM authentication tag.
     */
    public String decrypt(String encryptedPayload) {
        if (encryptedPayload == null || encryptedPayload.isBlank()) {
            throw new TokenEncryptionException("Encrypted token payload must not be null or blank");
        }

        String[] parts = encryptedPayload.split(DELIMITER, -1);
        if (parts.length != 3 || !FORMAT_VERSION.equals(parts[0])) {
            throw new TokenEncryptionException("Invalid encrypted token format");
        }

        byte[] iv;
        byte[] ciphertext;
        try {
            iv = Base64.getDecoder().decode(parts[1]);
            ciphertext = Base64.getDecoder().decode(parts[2]);
        } catch (IllegalArgumentException ex) {
            throw new TokenEncryptionException("Invalid encrypted token encoding", ex);
        }

        if (iv.length != IV_LENGTH_BYTES || ciphertext.length < GCM_TAG_LENGTH_BYTES) {
            throw new TokenEncryptionException("Invalid encrypted token structure");
        }

        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] plaintextBytes = cipher.doFinal(ciphertext);
            return new String(plaintextBytes, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new TokenEncryptionException("Failed to decrypt token", ex);
        }
    }

    /**
     * Decrypts an optional token envelope, returning {@code null} when input is {@code null}.
     */
    public String decryptNullable(String encryptedPayload) {
        return encryptedPayload == null ? null : decrypt(encryptedPayload);
    }

    private static SecretKey parseAes256Key(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException(
                    "Token encryption key must be configured via SOCIAL_TOKEN_ENCRYPTION_KEY"
            );
        }

        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Token encryption key must be valid Base64", ex);
        }

        if (keyBytes.length != AES_256_KEY_BYTES) {
            Arrays.fill(keyBytes, (byte) 0);
            throw new IllegalStateException(
                    "Token encryption key must decode to 256 bits (32 bytes)"
            );
        }

        try {
            return new SecretKeySpec(keyBytes, "AES");
        } finally {
            Arrays.fill(keyBytes, (byte) 0);
        }
    }
}
