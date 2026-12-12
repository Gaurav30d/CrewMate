package com.crewmate.social.repository;

import com.crewmate.social.crypto.PkceUtils;
import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.entity.OAuthTransaction;
import com.crewmate.social.entity.SocialPlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class OAuthTransactionRepositoryTest {

    @Autowired
    private OAuthTransactionRepository oauthTransactionRepository;

    @Autowired
    private TokenEncryptionService tokenEncryptionService;

    @BeforeEach
    void setUp() {
        oauthTransactionRepository.deleteAll();
    }

    @Test
    void persistsHashedStateAndEncryptedVerifierWithExpirationChecks() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String rawState = PkceUtils.generateState();
        String stateHash = PkceUtils.hashState(rawState);
        String rawVerifier = PkceUtils.generateCodeVerifier();

        Instant createdAt = Instant.now();
        Instant expiresAt = createdAt.plus(Duration.ofMinutes(10));

        OAuthTransaction txA = buildTransaction(userA, stateHash, tokenEncryptionService.encrypt(rawVerifier), createdAt, expiresAt);
        OAuthTransaction txB = buildTransaction(
                userB,
                PkceUtils.hashState(PkceUtils.generateState()),
                tokenEncryptionService.encrypt(PkceUtils.generateCodeVerifier()),
                createdAt,
                expiresAt
        );

        OAuthTransaction savedA = oauthTransactionRepository.saveAndFlush(txA);
        oauthTransactionRepository.saveAndFlush(txB);

        assertThat(savedA.getId()).isNotNull();
        assertThat(savedA.getStateHash()).isEqualTo(stateHash);
        assertThat(savedA.getStateHash()).isNotEqualTo(rawState);
        assertThat(tokenEncryptionService.decrypt(savedA.getEncryptedCodeVerifier())).isEqualTo(rawVerifier);
        assertThat(savedA.isConsumed()).isFalse();
        assertThat(savedA.isExpired(createdAt.plus(Duration.ofMinutes(9)))).isFalse();
        assertThat(savedA.isExpired(expiresAt)).isTrue();

        assertThat(oauthTransactionRepository.findByStateHashAndPlatform(stateHash, SocialPlatform.YOUTUBE))
                .isPresent()
                .get()
                .extracting(OAuthTransaction::getUserId)
                .isEqualTo(userA);
        assertThat(oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userA)).hasSize(1);
        assertThat(oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userB)).hasSize(1);
    }

    @Test
    void enforcesUniqueStateHashConstraint() {
        String duplicateHash = PkceUtils.hashState(PkceUtils.generateState());
        Instant now = Instant.now();

        oauthTransactionRepository.saveAndFlush(buildTransaction(
                UUID.randomUUID(),
                duplicateHash,
                tokenEncryptionService.encrypt(PkceUtils.generateCodeVerifier()),
                now,
                now.plus(Duration.ofMinutes(10))
        ));

        OAuthTransaction duplicate = buildTransaction(
                UUID.randomUUID(),
                duplicateHash,
                tokenEncryptionService.encrypt(PkceUtils.generateCodeVerifier()),
                now,
                now.plus(Duration.ofMinutes(10))
        );

        assertThatThrownBy(() -> oauthTransactionRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void consumeIfValidConsumesOnlyOnceAndRejectsExpiredOrAlreadyConsumedTransactions() {
        Instant now = Instant.now();
        OAuthTransaction validTx = oauthTransactionRepository.saveAndFlush(buildTransaction(
                UUID.randomUUID(),
                PkceUtils.hashState(PkceUtils.generateState()),
                tokenEncryptionService.encrypt(PkceUtils.generateCodeVerifier()),
                now,
                now.plus(Duration.ofMinutes(10))
        ));

        int firstConsume = oauthTransactionRepository.consumeIfValid(validTx.getId(), now, now);
        int secondConsume = oauthTransactionRepository.consumeIfValid(validTx.getId(), now, now);

        assertThat(firstConsume).isEqualTo(1);
        assertThat(secondConsume).isZero();

        OAuthTransaction expiredTx = oauthTransactionRepository.saveAndFlush(buildTransaction(
                UUID.randomUUID(),
                PkceUtils.hashState(PkceUtils.generateState()),
                tokenEncryptionService.encrypt(PkceUtils.generateCodeVerifier()),
                now.minus(Duration.ofMinutes(15)),
                now.minus(Duration.ofMinutes(5))
        ));

        assertThat(oauthTransactionRepository.consumeIfValid(expiredTx.getId(), now, now)).isZero();
    }

    @Test
    void concurrentConsumeIfValidAllowsOnlyOneThreadToConsumeTransaction() throws Exception {
        Instant now = Instant.now();
        OAuthTransaction tx = oauthTransactionRepository.saveAndFlush(buildTransaction(
                UUID.randomUUID(),
                PkceUtils.hashState(PkceUtils.generateState()),
                tokenEncryptionService.encrypt(PkceUtils.generateCodeVerifier()),
                now,
                now.plus(Duration.ofMinutes(10))
        ));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<Integer> task = () -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return oauthTransactionRepository.consumeIfValid(tx.getId(), now, now);
            };

            Future<Integer> future1 = pool.submit(task);
            Future<Integer> future2 = pool.submit(task);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> results = List.of(
                    future1.get(5, TimeUnit.SECONDS),
                    future2.get(5, TimeUnit.SECONDS)
            );
            assertThat(results).containsExactlyInAnyOrder(1, 0);
        } finally {
            pool.shutdownNow();
        }
    }

    private OAuthTransaction buildTransaction(
            UUID userId,
            String stateHash,
            String encryptedVerifier,
            Instant createdAt,
            Instant expiresAt
    ) {
        OAuthTransaction transaction = new OAuthTransaction();
        transaction.setUserId(userId);
        transaction.setPlatform(SocialPlatform.YOUTUBE);
        transaction.setStateHash(stateHash);
        transaction.setEncryptedCodeVerifier(encryptedVerifier);
        transaction.setCreatedAt(createdAt);
        transaction.setExpiresAt(expiresAt);
        return transaction;
    }
}
