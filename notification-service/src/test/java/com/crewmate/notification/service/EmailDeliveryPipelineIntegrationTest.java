package com.crewmate.notification.service;

import com.crewmate.notification.config.EmailProperties;
import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
import com.crewmate.notification.exception.EmailDeliveryException;
import com.crewmate.notification.exception.PermanentEmailFailureException;
import com.crewmate.notification.exception.TransientEmailFailureException;
import com.crewmate.notification.repository.EmailDeliveryRepository;
import com.crewmate.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "crewmate.email.enabled=true")
@ActiveProfiles("test")
class EmailDeliveryPipelineIntegrationTest {

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private EmailDeliveryRepository emailDeliveryRepository;

    @Autowired
    private EmailOutboxService emailOutboxService;

    @Autowired
    private EmailDeliveryPublisher emailDeliveryPublisher;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private AuthUserEmailClient authUserEmailClient;

    @MockitoBean
    private EmailSender emailSender;

    @BeforeEach
    void setUp() {
        reset(authUserEmailClient, emailSender);
        emailDeliveryRepository.deleteAll();
        notificationRepository.deleteAll();
    }

    @Test
    void successfulDeliveryCachesRecipientEmailMarksSentAndPreventsAuthReLookupOnRetry() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        enqueueReminder(eventId, userId, "Publish Trailer");

        when(authUserEmailClient.fetchUserEmail(userId)).thenReturn("creator@example.com");
        doThrow(new EmailDeliveryException("Temporary SMTP outage"))
                .doNothing()
                .when(emailSender).sendEmail(anyString(), anyString(), anyString());

        // Attempt 1: resolves and caches recipientEmail, fails SMTP, schedules retry #1.
        assertThat(emailDeliveryPublisher.publishPendingEmails()).isZero();

        EmailDelivery afterFailure = emailDeliveryRepository.findByEventId(eventId).orElseThrow();
        assertThat(afterFailure.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);
        assertThat(afterFailure.getRetryCount()).isEqualTo(1);
        assertThat(afterFailure.getRecipientEmail()).isEqualTo("creator@example.com");
        assertThat(afterFailure.getProcessingStartedAt()).isNull();
        assertThat(afterFailure.getLastError()).contains("EmailDeliveryException");

        // Immediate poll before backoff expires does not re-claim.
        assertThat(emailDeliveryPublisher.publishPendingEmails()).isZero();

        // Wait past 100ms test backoff and retry: Auth Service must NOT be called again.
        Thread.sleep(150);
        assertThat(emailDeliveryPublisher.publishPendingEmails()).isEqualTo(1);

        verify(authUserEmailClient, times(1)).fetchUserEmail(userId);
        verify(emailSender, times(2)).sendEmail(anyString(), anyString(), anyString());

        EmailDelivery sent = emailDeliveryRepository.findByEventId(eventId).orElseThrow();
        assertThat(sent.getStatus()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(sent.getSentAt()).isNotNull();
        assertThat(sent.getProcessingStartedAt()).isNull();
        assertThat(sent.getLastError()).isNull();

        // In-app notification remained single despite email retry.
        assertThat(notificationRepository.count()).isEqualTo(1);
    }

    @Test
    void auth404AndInvalidRecipientMarkFailedWithoutRetriesAndTransientFailureExhaustsMaxRetries() {
        UUID notFoundEventId = UUID.randomUUID();
        UUID notFoundUserId = UUID.randomUUID();
        enqueueReminder(notFoundEventId, notFoundUserId, "Missing User Task");
        when(authUserEmailClient.fetchUserEmail(notFoundUserId))
                .thenThrow(new PermanentEmailFailureException("404 User not found"));

        assertThat(emailDeliveryPublisher.publishPendingEmails()).isZero();
        EmailDelivery permanentFailed = emailDeliveryRepository.findByEventId(notFoundEventId).orElseThrow();
        assertThat(permanentFailed.getStatus()).isEqualTo(EmailDeliveryStatus.FAILED);
        assertThat(permanentFailed.getRetryCount()).isEqualTo(1);
        assertThat(permanentFailed.getProcessingStartedAt()).isNull();

        // Cached invalid recipient address also transitions immediately to FAILED.
        UUID invalidRecipientEventId = UUID.randomUUID();
        UUID invalidUserId = UUID.randomUUID();
        enqueueReminder(invalidRecipientEventId, invalidUserId, "Bad Address Task");
        EmailDelivery badCached = emailDeliveryRepository.findByEventId(invalidRecipientEventId).orElseThrow();
        badCached.setRecipientEmail("not-valid-email");
        emailDeliveryRepository.saveAndFlush(badCached);

        assertThat(emailDeliveryPublisher.publishPendingEmails()).isZero();
        EmailDelivery invalidFailed = emailDeliveryRepository.findByEventId(invalidRecipientEventId).orElseThrow();
        assertThat(invalidFailed.getStatus()).isEqualTo(EmailDeliveryStatus.FAILED);
        assertThat(invalidFailed.getProcessingStartedAt()).isNull();

        // Transient Auth 5xx exhausts maxRetries (3 in test config) and transitions to FAILED.
        UUID transientEventId = UUID.randomUUID();
        UUID transientUserId = UUID.randomUUID();
        enqueueReminder(transientEventId, transientUserId, "Transient 503 Task");
        when(authUserEmailClient.fetchUserEmail(transientUserId))
                .thenThrow(new TransientEmailFailureException("503 Service Unavailable"));

        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThat(emailDeliveryPublisher.publishPendingEmails()).isZero();
            EmailDelivery updated = emailDeliveryRepository.findByEventId(transientEventId).orElseThrow();
            if (attempt < 3) {
                updated.setNextAttemptAt(Instant.now().minusSeconds(1).truncatedTo(ChronoUnit.MILLIS));
                emailDeliveryRepository.saveAndFlush(updated);
            }
        }

        EmailDelivery exhausted = emailDeliveryRepository.findByEventId(transientEventId).orElseThrow();
        assertThat(exhausted.getStatus()).isEqualTo(EmailDeliveryStatus.FAILED);
        assertThat(exhausted.getRetryCount()).isEqualTo(3);
        assertThat(exhausted.getProcessingStartedAt()).isNull();
    }

    @Test
    void concurrentClaimsSkipLockedRowsAndConditionalStateTransitionsProtectSentAndClaims() throws Exception {
        UUID firstEventId = UUID.randomUUID();
        UUID secondEventId = UUID.randomUUID();
        enqueueReminder(firstEventId, UUID.randomUUID(), "First Concurrent Email");
        enqueueReminder(secondEventId, UUID.randomUUID(), "Second Concurrent Email");

        EmailDelivery first = emailDeliveryRepository.findByEventId(firstEventId).orElseThrow();
        EmailDelivery second = emailDeliveryRepository.findByEventId(secondEventId).orElseThrow();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        first.setNextAttemptAt(now.minusSeconds(120));
        second.setNextAttemptAt(now.minusSeconds(60));
        emailDeliveryRepository.saveAllAndFlush(List.of(first, second));

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        CountDownLatch firstLockedLatch = new CountDownLatch(1);
        CountDownLatch releaseFirstLatch = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<UUID> firstClaim = executor.submit(() -> txTemplate.execute(status -> {
                List<UUID> ids = emailDeliveryRepository.findDueCandidateIds(
                        EmailDeliveryStatus.PENDING, Instant.now(), 3, PageRequest.of(0, 1)
                );
                List<EmailDelivery> batch = emailDeliveryRepository.findDueForProcessing(
                        ids, EmailDeliveryStatus.PENDING, Instant.now(), 3
                );
                assertThat(batch).hasSize(1);
                EmailDelivery claimed = batch.get(0);
                claimed.setStatus(EmailDeliveryStatus.PROCESSING);
                claimed.setProcessingStartedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
                emailDeliveryRepository.saveAndFlush(claimed);
                firstLockedLatch.countDown();
                try {
                    assertThat(releaseFirstLatch.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return claimed.getId();
            }));

            assertThat(firstLockedLatch.await(5, TimeUnit.SECONDS)).isTrue();
            Future<List<EmailDelivery>> secondClaim = executor.submit(() ->
                    emailOutboxService.claimPendingDeliveries(10, 3, Duration.ofSeconds(60))
            );

            List<EmailDelivery> secondBatch = secondClaim.get(5, TimeUnit.SECONDS);
            releaseFirstLatch.countDown();
            UUID firstId = firstClaim.get(5, TimeUnit.SECONDS);

            assertThat(secondBatch).hasSize(1);
            assertThat(secondBatch.get(0).getId()).isNotEqualTo(firstId);
        }

        // Simulate stale publisher vs newer publisher on second record and SENT immutability.
        EmailDelivery activeSecond = emailDeliveryRepository.findById(second.getId()).orElseThrow();
        int oldRetry = activeSecond.getRetryCount();
        Instant oldStartedAt = activeSecond.getProcessingStartedAt();

        activeSecond.setProcessingStartedAt(Instant.now().minusSeconds(120).truncatedTo(ChronoUnit.MILLIS));
        emailDeliveryRepository.saveAndFlush(activeSecond);

        List<EmailDelivery> reclaimed = emailOutboxService.claimPendingDeliveries(10, 3, Duration.ofSeconds(60));
        assertThat(reclaimed).hasSize(1);
        EmailDelivery newClaim = reclaimed.get(0);
        assertThat(newClaim.getRetryCount()).isEqualTo(oldRetry + 1);

        // Old publisher claim cannot mark SENT or FAILED over newer claim.
        assertThat(emailOutboxService.markSent(activeSecond.getId(), oldRetry, oldStartedAt)).isFalse();
        assertThat(emailOutboxService.markTransientFailure(
                activeSecond.getId(), oldRetry, oldStartedAt, new RuntimeException("Stale"), 3, 100L)).isFalse();

        // Newer claim marks SENT cleanly and SENT cannot revert.
        assertThat(emailOutboxService.markSent(
                newClaim.getId(), newClaim.getRetryCount(), newClaim.getProcessingStartedAt())).isTrue();
        assertThat(emailOutboxService.markTransientFailure(
                newClaim.getId(), new RuntimeException("Late fail"), 3, 100L)).isFalse();
        assertThat(emailOutboxService.markPermanentlyFailed(
                newClaim.getId(), new RuntimeException("Late permanent fail"))).isFalse();
        assertThat(emailDeliveryRepository.findById(newClaim.getId()).orElseThrow().getStatus())
                .isEqualTo(EmailDeliveryStatus.SENT);
    }

    @Test
    void staleProcessingRecoveryAndBackoffCapAndDisabledPublisherBehavior() {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        enqueueReminder(eventId, userId, "Disabled Flag Task");

        // Publisher instantiated with enabled=false leaves PENDING record untouched.
        EmailDeliveryPublisher disabledPublisher = new EmailDeliveryPublisher(
                new EmailProperties(false, "noreply@crewmate.test"),
                emailOutboxService,
                authUserEmailClient,
                emailSender,
                10,
                3,
                100L,
                2000L,
                1000L
        );
        assertThat(disabledPublisher.publishPendingEmails()).isZero();
        verifyNoInteractions(authUserEmailClient, emailSender);
        assertThat(emailDeliveryRepository.findByEventId(eventId).orElseThrow().getStatus())
                .isEqualTo(EmailDeliveryStatus.PENDING);

        // Verify 5-minute exponential backoff cap at high retry counts.
        EmailDelivery delivery = emailDeliveryRepository.findByEventId(eventId).orElseThrow();
        Instant beforeCapCheck = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        delivery.setStatus(EmailDeliveryStatus.PROCESSING);
        delivery.setRetryCount(8);
        delivery.setProcessingStartedAt(beforeCapCheck);
        emailDeliveryRepository.saveAndFlush(delivery);

        assertThat(emailOutboxService.markTransientFailure(
                delivery.getId(), 8, beforeCapCheck, new RuntimeException("Cap"), 20, 5000L)).isTrue();
        EmailDelivery capped = emailDeliveryRepository.findById(delivery.getId()).orElseThrow();
        long delayMs = Duration.between(beforeCapCheck, capped.getNextAttemptAt()).toMillis();
        assertThat(delayMs).isBetween(295_000L, 301_000L);
    }

    @Test
    void outdatedBacklogIsExpiredWhileRecentRemindersAreStillSent() {
        UUID outdatedEventId = UUID.randomUUID();
        UUID recentEventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(authUserEmailClient.fetchUserEmail(userId)).thenReturn("creator@crewmate.test");
        enqueueReminder(outdatedEventId, userId, "Queued while email was disabled");
        enqueueReminder(recentEventId, userId, "Fresh reminder");
        jdbcTemplate.update("UPDATE email_deliveries SET created_at = ? WHERE event_id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(25))), outdatedEventId);

        assertThat(emailDeliveryPublisher.publishPendingEmails()).isEqualTo(1);

        EmailDelivery outdated = emailDeliveryRepository.findByEventId(outdatedEventId).orElseThrow();
        assertThat(outdated.getStatus()).isEqualTo(EmailDeliveryStatus.FAILED);
        assertThat(outdated.getLastError()).startsWith("Expired");
        assertThat(emailDeliveryRepository.findByEventId(recentEventId).orElseThrow().getStatus())
                .isEqualTo(EmailDeliveryStatus.SENT);
    }

    private void enqueueReminder(UUID eventId, UUID userId, String taskTitle) {
        TaskReminderEvent event = new TaskReminderEvent(
                eventId,
                UUID.randomUUID(),
                userId,
                taskTitle,
                Instant.parse("2026-12-15T12:00:00Z"),
                Instant.parse("2026-12-15T11:00:00Z"),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
        notificationService.createTaskReminderNotification(event);
    }
}
