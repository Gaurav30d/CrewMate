package com.crewmate.notification.service;

import com.crewmate.notification.config.EmailProperties;
import com.crewmate.notification.entity.EmailDelivery;
import com.crewmate.notification.entity.EmailDeliveryStatus;
import com.crewmate.notification.exception.EmailDeliveryException;
import com.crewmate.notification.exception.PermanentEmailFailureException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailDeliveryPublisherTest {

    @Mock
    private EmailOutboxService outboxService;

    @Mock
    private AuthUserEmailClient authUserEmailClient;

    @Mock
    private EmailSender emailSender;

    @Test
    void doesNothingWhenEmailDeliveryIsDisabled() {
        EmailDeliveryPublisher publisher = createPublisher(false);

        int sent = publisher.publishPendingEmails();

        assertThat(sent).isZero();
        verifyNoInteractions(outboxService, authUserEmailClient, emailSender);
    }

    @Test
    void usesCachedRecipientEmailWithoutCallingAuthServiceAndMarksSent() {
        EmailDeliveryPublisher publisher = createPublisher(true);
        EmailDelivery record = buildDelivery(UUID.randomUUID(), "cached@example.com");

        when(outboxService.claimPendingDeliveries(10, 3, Duration.ofMillis(5000)))
                .thenReturn(List.of(record));
        when(outboxService.markSent(record.getId(), 0, record.getProcessingStartedAt())).thenReturn(true);

        int sent = publisher.publishPendingEmails();

        assertThat(sent).isEqualTo(1);
        verifyNoInteractions(authUserEmailClient);
        verify(emailSender).sendEmail("cached@example.com", record.getSubject(), record.getBody());
        verify(outboxService).markSent(record.getId(), 0, record.getProcessingStartedAt());
    }

    @Test
    void resolvesAndCachesEmailThenSchedulesTransientRetryOnSmtpFailure() {
        EmailDeliveryPublisher publisher = createPublisher(true);
        EmailDelivery record = buildDelivery(UUID.randomUUID(), null);

        when(outboxService.claimPendingDeliveries(10, 3, Duration.ofMillis(5000)))
                .thenReturn(List.of(record));
        when(authUserEmailClient.fetchUserEmail(record.getUserId())).thenReturn("creator@example.com");
        when(outboxService.cacheRecipientEmail(
                record.getId(), 0, record.getProcessingStartedAt(), "creator@example.com")).thenReturn(true);
        doThrow(new EmailDeliveryException("SMTP temporary error"))
                .when(emailSender).sendEmail("creator@example.com", record.getSubject(), record.getBody());

        int sent = publisher.publishPendingEmails();

        assertThat(sent).isZero();
        verify(outboxService).cacheRecipientEmail(
                record.getId(), 0, record.getProcessingStartedAt(), "creator@example.com");
        verify(outboxService, never()).markSent(any(), eq(0), any());
        verify(outboxService).markTransientFailure(
                eq(record.getId()),
                eq(0),
                eq(record.getProcessingStartedAt()),
                any(EmailDeliveryException.class),
                eq(3),
                eq(100L)
        );
    }

    @Test
    void marksPermanentlyFailedWhenAuthLookupReturns404() {
        EmailDeliveryPublisher publisher = createPublisher(true);
        EmailDelivery record = buildDelivery(UUID.randomUUID(), null);

        when(outboxService.claimPendingDeliveries(10, 3, Duration.ofMillis(5000)))
                .thenReturn(List.of(record));
        when(authUserEmailClient.fetchUserEmail(record.getUserId()))
                .thenThrow(new PermanentEmailFailureException("404 Not Found"));

        int sent = publisher.publishPendingEmails();

        assertThat(sent).isZero();
        verifyNoInteractions(emailSender);
        verify(outboxService).markPermanentlyFailed(
                eq(record.getId()),
                eq(0),
                eq(record.getProcessingStartedAt()),
                any(PermanentEmailFailureException.class)
        );
    }

    private EmailDeliveryPublisher createPublisher(boolean enabled) {
        return new EmailDeliveryPublisher(
                new EmailProperties(enabled, "noreply@crewmate.test"),
                outboxService,
                authUserEmailClient,
                emailSender,
                10,
                3,
                100L,
                2000L,
                5000L
        );
    }

    private EmailDelivery buildDelivery(UUID id, String recipientEmail) {
        EmailDelivery delivery = new EmailDelivery();
        delivery.setId(id);
        delivery.setEventId(UUID.randomUUID());
        delivery.setUserId(UUID.randomUUID());
        delivery.setTaskId(UUID.randomUUID());
        delivery.setRecipientEmail(recipientEmail);
        delivery.setSubject("Task Reminder: Publish Short");
        delivery.setBody("Reminder body");
        delivery.setStatus(EmailDeliveryStatus.PROCESSING);
        delivery.setRetryCount(0);
        delivery.setProcessingStartedAt(Instant.parse("2026-12-10T10:00:00Z"));
        return delivery;
    }
}
