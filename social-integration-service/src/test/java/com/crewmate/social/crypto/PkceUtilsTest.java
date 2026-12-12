package com.crewmate.social.crypto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PkceUtilsTest {

    @Test
    void generatesUnpredictableUrlSafeStateWithoutPadding() {
        String state1 = PkceUtils.generateState();
        String state2 = PkceUtils.generateState();

        assertThat(state1).isNotBlank();
        assertThat(state1).doesNotContain("=");
        assertThat(state1).matches("^[A-Za-z0-9_-]{43}$");
        assertThat(state1).isNotEqualTo(state2);
    }

    @Test
    void generatesRfc7636CompliantCodeVerifierAndS256ChallengeWithoutPadding() throws Exception {
        String verifier = PkceUtils.generateCodeVerifier();

        assertThat(verifier.length()).isBetween(43, 128);
        assertThat(verifier).matches("^[A-Za-z0-9_-]+$");
        assertThat(verifier).doesNotContain("=");

        String challenge = PkceUtils.deriveCodeChallenge(verifier);
        byte[] expectedDigest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.US_ASCII));
        String expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(expectedDigest);

        assertThat(challenge).isEqualTo(expectedChallenge);
        assertThat(challenge).doesNotContain("=");
    }

    @Test
    void rejectsOutOfRangeCodeVerifier() {
        assertThatThrownBy(() -> PkceUtils.deriveCodeChallenge(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PkceUtils.deriveCodeChallenge("too-short"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PkceUtils.deriveCodeChallenge("a".repeat(129)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void hashesStateDeterministicallyAndSupportsConstantTimeComparison() {
        String rawState = PkceUtils.generateState();
        String hash1 = PkceUtils.hashState(rawState);
        String hash2 = PkceUtils.hashState(rawState);
        String otherHash = PkceUtils.hashState(PkceUtils.generateState());

        assertThat(hash1).hasSize(64);
        assertThat(hash1).isNotEqualTo(rawState);
        assertThat(hash1).isEqualTo(hash2);
        assertThat(PkceUtils.constantTimeEquals(hash1, hash2)).isTrue();
        assertThat(PkceUtils.constantTimeEquals(hash1, otherHash)).isFalse();
        assertThat(PkceUtils.constantTimeEquals(hash1, null)).isFalse();
        assertThat(PkceUtils.constantTimeEquals(null, hash1)).isFalse();
    }
}
