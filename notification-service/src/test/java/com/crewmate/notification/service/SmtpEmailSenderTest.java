package com.crewmate.notification.service;

import com.crewmate.notification.config.EmailProperties;
import com.crewmate.notification.exception.EmailDeliveryException;
import com.crewmate.notification.exception.InvalidEmailRecipientException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class SmtpEmailSenderTest {

    @Mock
    private JavaMailSender javaMailSender;

    @Test
    void sendEmailBuildsSimpleMailMessageAndDelegatesToJavaMailSender() {
        SmtpEmailSender sender = new SmtpEmailSender(
                javaMailSender,
                new EmailProperties(true, "noreply@crewmate.test")
        );

        sender.sendEmail("  creator@example.com ", "  Task Reminder: Edit Reel  ", "Reminder body");

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender).send(messageCaptor.capture());

        SimpleMailMessage message = messageCaptor.getValue();
        assertThat(message.getFrom()).isEqualTo("noreply@crewmate.test");
        assertThat(message.getTo()).containsExactly("creator@example.com");
        assertThat(message.getSubject()).isEqualTo("Task Reminder: Edit Reel");
        assertThat(message.getText()).isEqualTo("Reminder body");
    }

    @Test
    void rejectsInvalidRecipientsWithoutCallingJavaMailSender() {
        SmtpEmailSender sender = new SmtpEmailSender(
                javaMailSender,
                new EmailProperties(true, "noreply@crewmate.test")
        );

        assertThatThrownBy(() -> sender.sendEmail(null, "Subject", "Body"))
                .isInstanceOf(InvalidEmailRecipientException.class);
        assertThatThrownBy(() -> sender.sendEmail("   ", "Subject", "Body"))
                .isInstanceOf(InvalidEmailRecipientException.class);
        assertThatThrownBy(() -> sender.sendEmail("not-an-email", "Subject", "Body"))
                .isInstanceOf(InvalidEmailRecipientException.class);
        assertThatThrownBy(() -> sender.sendEmail("user@nodot", "Subject", "Body"))
                .isInstanceOf(InvalidEmailRecipientException.class);
        assertThatThrownBy(() -> sender.sendEmail("user@example.com\r\nBcc: attacker@evil.com", "Subject", "Body"))
                .isInstanceOf(InvalidEmailRecipientException.class);

        verifyNoInteractions(javaMailSender);
    }

    @Test
    void wrapsSmtpFailureInEmailDeliveryExceptionAndRejectsMissingFrom() {
        SmtpEmailSender missingFrom = new SmtpEmailSender(
                javaMailSender,
                new EmailProperties(true, " ")
        );
        assertThatThrownBy(() -> missingFrom.sendEmail("creator@example.com", "Subject", "Body"))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessageContaining("MAIL_FROM");

        SmtpEmailSender sender = new SmtpEmailSender(
                javaMailSender,
                new EmailProperties(true, "noreply@crewmate.test")
        );
        doThrow(new MailSendException("SMTP connection timed out"))
                .when(javaMailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> sender.sendEmail("creator@example.com", "Subject", "Body"))
                .isInstanceOf(EmailDeliveryException.class)
                .hasCauseInstanceOf(MailSendException.class);
    }

    @Test
    void skipsSendingWhenEmailDeliveryIsDisabled() {
        SmtpEmailSender sender = new SmtpEmailSender(
                javaMailSender,
                new EmailProperties(false, "noreply@crewmate.test")
        );

        sender.sendEmail("creator@example.com", "Subject", "Body");

        verifyNoInteractions(javaMailSender);
    }
}
