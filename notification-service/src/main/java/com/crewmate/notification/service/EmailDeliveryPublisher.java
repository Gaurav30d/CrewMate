package com.crewmate.notification.service;

import com.crewmate.notification.config.EmailProperties;
import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.exception.EmailDeliveryException;
import com.crewmate.notification.exception.InvalidEmailRecipientException;
import com.crewmate.notification.exception.PermanentEmailFailureException;
import com.crewmate.notification.exception.TransientEmailFailureException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * Polls pending {@link EmailDelivery} outbox records and sends emails outside open database transactions.
 * <p>
 * Delivery semantics: provides at-least-once SMTP delivery up to {@code maxRetries} total attempts
 * (including the initial attempt), with exponential backoff capped at 5 minutes. If the SMTP server
 * accepts a message and this process crashes before {@link EmailOutboxService#markSent} commits,
 * stale {@code PROCESSING} recovery will reclaim the record after {@code staleProcessingMs} and may
 * send a duplicate email. To prevent premature stale reclamation, configure
 * {@code staleProcessingMs > batchSize * sendTimeoutMs}.
 */
@Service
public class EmailDeliveryPublisher {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryPublisher.class);

    private final EmailProperties emailProperties;
    private final EmailOutboxService outboxService;
    private final AuthUserEmailClient authUserEmailClient;
    private final EmailSender emailSender;
    private final int batchSize;
    private final int maxRetries;
    private final long retryBackoffMs;
    private final long sendTimeoutMs;
    private final long staleProcessingMs;

    public EmailDeliveryPublisher(
            EmailProperties emailProperties,
            EmailOutboxService outboxService,
            AuthUserEmailClient authUserEmailClient,
            EmailSender emailSender,
            @Value("${crewmate.email.outbox.batch-size:10}") int batchSize,
            @Value("${crewmate.email.outbox.max-retries:5}") int maxRetries,
            @Value("${crewmate.email.outbox.retry-backoff-ms:5000}") long retryBackoffMs,
            @Value("${crewmate.email.outbox.send-timeout-ms:5000}") long sendTimeoutMs,
            @Value("${crewmate.email.outbox.stale-processing-ms:120000}") long staleProcessingMs
    ) {
        this.emailProperties = emailProperties;
        this.outboxService = outboxService;
        this.authUserEmailClient = authUserEmailClient;
        this.emailSender = emailSender;
        this.batchSize = Math.max(batchSize, 1);
        this.maxRetries = Math.max(maxRetries, 1);
        this.retryBackoffMs = Math.max(retryBackoffMs, 100L);
        this.sendTimeoutMs = Math.max(sendTimeoutMs, 100L);
        this.staleProcessingMs = Math.max(staleProcessingMs, 1000L);

        long maxBatchDurationMs = (long) this.batchSize * this.sendTimeoutMs;
        if (this.staleProcessingMs <= maxBatchDurationMs) {
            log.warn("Configured email staleProcessingMs={}ms is not greater than max batch duration "
                            + "(batchSize={} * sendTimeoutMs={} = {}ms); increase staleProcessingMs or lower batchSize",
                    this.staleProcessingMs, this.batchSize, this.sendTimeoutMs, maxBatchDurationMs);
        }
    }

    @Scheduled(fixedDelayString = "${crewmate.email.outbox.poll-interval-ms:10000}")
    public void pollEmailOutbox() {
        publishPendingEmails();
    }

    /**
     * Claims due email deliveries when email delivery is enabled, resolves and caches recipient emails,
     * dispatches SMTP messages outside DB transactions, and applies claim-verified status updates.
     *
     * @return number of deliveries marked {@code SENT}
     */
    public int publishPendingEmails() {
        if (!emailProperties.enabled()) {
            return 0;
        }

        List<EmailDelivery> claimed = outboxService.claimPendingDeliveries(
                batchSize,
                maxRetries,
                Duration.ofMillis(staleProcessingMs)
        );
        if (claimed.isEmpty()) {
            return 0;
        }

        int sentCount = 0;
        for (EmailDelivery record : claimed) {
            if (processSingleDelivery(record)) {
                sentCount++;
            }
        }
        return sentCount;
    }

    private boolean processSingleDelivery(EmailDelivery record) {
        try {
            String recipientEmail = resolveAndCacheRecipient(record);
            if (recipientEmail == null) {
                return false;
            }

            emailSender.sendEmail(recipientEmail, record.getSubject(), record.getBody());

            return outboxService.markSent(
                    record.getId(),
                    record.getRetryCount(),
                    record.getProcessingStartedAt()
            );
        } catch (PermanentEmailFailureException | InvalidEmailRecipientException ex) {
            log.warn("Permanent email delivery failure for eventId={} taskId={}: {}",
                    record.getEventId(), record.getTaskId(), ex.getMessage());
            outboxService.markPermanentlyFailed(
                    record.getId(),
                    record.getRetryCount(),
                    record.getProcessingStartedAt(),
                    ex
            );
            return false;
        } catch (TransientEmailFailureException | EmailDeliveryException ex) {
            log.warn("Transient email delivery failure for eventId={} taskId={}: {}",
                    record.getEventId(), record.getTaskId(), ex.getMessage());
            outboxService.markTransientFailure(
                    record.getId(),
                    record.getRetryCount(),
                    record.getProcessingStartedAt(),
                    ex,
                    maxRetries,
                    retryBackoffMs
            );
            return false;
        } catch (RuntimeException ex) {
            log.error("Unexpected email delivery failure for eventId={} taskId={}: {}",
                    record.getEventId(), record.getTaskId(), ex.getMessage());
            outboxService.markTransientFailure(
                    record.getId(),
                    record.getRetryCount(),
                    record.getProcessingStartedAt(),
                    ex,
                    maxRetries,
                    retryBackoffMs
            );
            return false;
        }
    }

    private String resolveAndCacheRecipient(EmailDelivery record) {
        String cachedEmail = record.getRecipientEmail();
        if (cachedEmail != null && !cachedEmail.isBlank()) {
            return EmailAddressValidator.validateAndNormalize(cachedEmail, "Recipient");
        }

        String resolvedEmail = authUserEmailClient.fetchUserEmail(record.getUserId());
        boolean cached = outboxService.cacheRecipientEmail(
                record.getId(),
                record.getRetryCount(),
                record.getProcessingStartedAt(),
                resolvedEmail
        );
        if (!cached) {
            log.warn("Skipped SMTP send for deliveryId={} eventId={} because claim was superseded while resolving email",
                    record.getId(), record.getEventId());
            return null;
        }
        return resolvedEmail;
    }
}
