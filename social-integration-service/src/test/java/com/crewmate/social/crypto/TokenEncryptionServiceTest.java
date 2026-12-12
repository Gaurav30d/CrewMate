package com.crewmate.social.crypto;

import com.crewmate.social.config.JwtProperties;
import com.crewmate.social.config.TokenEncryptionConfig;
import com.crewmate.social.config.TokenEncryptionProperties;
import com.crewmate.social.exception.TokenEncryptionException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenEncryptionServiceTest {

    private static final String TEST_KEY_1 = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final String TEST_KEY_2 = Base64.getEncoder()
            .encodeToString("fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8));

    @Test
    void encryptAndDecryptRoundTripPreservesToken() {
        TokenEncryptionService service = new TokenEncryptionService(TEST_KEY_1);
        String originalToken = "ya29.a0AfH6SM-test-youtube-access-token-value";

        String encrypted = service.encrypt(originalToken);

        assertThat(encrypted).startsWith("v1:");
        assertThat(encrypted).isNotEqualTo(originalToken);
        assertThat(encrypted).doesNotContain(originalToken);
        assertThat(encrypted.split(":")).hasSize(3);
        assertThat(service.decrypt(encrypted)).isEqualTo(originalToken);
    }

    @Test
    void encryptingSamePlaintextProducesDifferentIvsAndCiphertexts() {
        TokenEncryptionService service = new TokenEncryptionService(TEST_KEY_1);
        String originalToken = "1//0g-test-refresh-token";

        String first = service.encrypt(originalToken);
        String second = service.encrypt(originalToken);

        assertThat(first).isNotEqualTo(second);
        String firstIv = first.split(":")[1];
        String secondIv = second.split(":")[1];
        assertThat(firstIv).isNotEqualTo(secondIv);
        assertThat(Base64.getDecoder().decode(firstIv)).hasSize(12);
        assertThat(service.decrypt(first)).isEqualTo(originalToken);
        assertThat(service.decrypt(second)).isEqualTo(originalToken);
    }

    @Test
    void decryptRejectsTamperedCiphertextOrGcmTag() {
        TokenEncryptionService service = new TokenEncryptionService(TEST_KEY_1);
        String encrypted = service.encrypt("sensitive-oauth-token");
        String[] parts = encrypted.split(":");

        byte[] ciphertextBytes = Base64.getDecoder().decode(parts[2]);
        ciphertextBytes[ciphertextBytes.length - 1] ^= 0x01;
        String tampered = parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(ciphertextBytes);

        assertThatThrownBy(() -> service.decrypt(tampered))
                .isInstanceOf(TokenEncryptionException.class)
                .hasMessage("Failed to decrypt token");
    }

    @Test
    void decryptRejectsTamperedIv() {
        TokenEncryptionService service = new TokenEncryptionService(TEST_KEY_1);
        String encrypted = service.encrypt("sensitive-oauth-token");
        String[] parts = encrypted.split(":");

        byte[] ivBytes = Base64.getDecoder().decode(parts[1]);
        ivBytes[0] ^= 0x01;
        String tampered = parts[0] + ":" + Base64.getEncoder().encodeToString(ivBytes) + ":" + parts[2];

        assertThatThrownBy(() -> service.decrypt(tampered))
                .isInstanceOf(TokenEncryptionException.class)
                .hasMessage("Failed to decrypt token");
    }

    @Test
    void decryptFailsWithDifferentEncryptionKey() {
        TokenEncryptionService encryptor = new TokenEncryptionService(TEST_KEY_1);
        TokenEncryptionService wrongKeyDecryptor = new TokenEncryptionService(TEST_KEY_2);

        String encrypted = encryptor.encrypt("youtube-token-secret");

        assertThatThrownBy(() -> wrongKeyDecryptor.decrypt(encrypted))
                .isInstanceOf(TokenEncryptionException.class)
                .hasMessage("Failed to decrypt token");
    }

    @Test
    void decryptRejectsMalformedPayloads() {
        TokenEncryptionService service = new TokenEncryptionService(TEST_KEY_1);

        assertThatThrownBy(() -> service.decrypt(null)).isInstanceOf(TokenEncryptionException.class);
        assertThatThrownBy(() -> service.decrypt("  ")).isInstanceOf(TokenEncryptionException.class);
        assertThatThrownBy(() -> service.decrypt("v2:abc:def")).isInstanceOf(TokenEncryptionException.class);
        assertThatThrownBy(() -> service.decrypt("v1:not-valid-base64!!!:abc")).isInstanceOf(TokenEncryptionException.class);
        assertThatThrownBy(() -> service.decrypt("v1:" + Base64.getEncoder().encodeToString(new byte[8]) + ":"
                + Base64.getEncoder().encodeToString(new byte[24])))
                .isInstanceOf(TokenEncryptionException.class);
    }

    @Test
    void initializationFailsSafelyForMissingOrInvalidKeysWithoutExposingKeyValue() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        String badBase64Key = "not@valid!base64-secret";

        assertThatThrownBy(() -> new TokenEncryptionService((String) null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOCIAL_TOKEN_ENCRYPTION_KEY");

        assertThatThrownBy(() -> new TokenEncryptionService("   "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOCIAL_TOKEN_ENCRYPTION_KEY");

        assertThatThrownBy(() -> new TokenEncryptionService(shortKey))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("256 bits")
                .hasMessageNotContaining(shortKey);

        assertThatThrownBy(() -> new TokenEncryptionService(badBase64Key))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Base64")
                .hasMessageNotContaining(badBase64Key);
    }

    @Test
    void configRejectsReusingJwtSecretAsEncryptionKey() {
        String sharedSecretAsBase64Key = Base64.getEncoder()
                .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
        JwtProperties jwtProps = new JwtProperties("0123456789abcdef0123456789abcdef", "crewmate-auth-service");
        TokenEncryptionProperties encryptionProps = new TokenEncryptionProperties(sharedSecretAsBase64Key);

        TokenEncryptionConfig config = new TokenEncryptionConfig(encryptionProps, jwtProps);
        assertThatThrownBy(() -> {
            var method = TokenEncryptionConfig.class.getDeclaredMethod("validateKeySeparation");
            method.setAccessible(true);
            method.invoke(config);
        }).hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void encryptRejectsNullOrBlankPlaintextAndNullableHelpersHandleNull() {
        TokenEncryptionService service = new TokenEncryptionService(TEST_KEY_1);

        assertThatThrownBy(() -> service.encrypt(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.encrypt("   ")).isInstanceOf(IllegalArgumentException.class);

        assertThat(service.encryptNullable(null)).isNull();
        assertThat(service.decryptNullable(null)).isNull();
    }
}
