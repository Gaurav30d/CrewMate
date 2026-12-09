package com.crewmate.notification.service;

import com.crewmate.notification.config.EmailProperties;
import com.crewmate.notification.exception.EmailDeliveryException;
import com.crewmate.notification.exception.InvalidEmailRecipientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Sends plain-text notification emails using Spring's {@link JavaMailSender}.
 */
@Service
@EnableConfigurationProperties(EmailProperties.class)
public class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final JavaMailSender directMailSender;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final EmailProperties emailProperties;

    @Autowired
    public SmtpEmailSender(ObjectProvider<JavaMailSender> mailSenderProvider, EmailProperties emailProperties) {
        this.directMailSender = null;
        this.mailSenderProvider = mailSenderProvider;
        this.emailProperties = emailProperties;
    }

    public SmtpEmailSender(JavaMailSender mailSender, EmailProperties emailProperties) {
        this.directMailSender = mailSender;
        this.mailSenderProvider = null;
        this.emailProperties = emailProperties;
    }

    @Override
    public void sendEmail(String recipient, String subject, String plainTextBody) {
        if (!emailProperties.enabled()) {
            log.debug("Email delivery is disabled; skipping SMTP send");
            return;
        }

        String normalizedRecipient = EmailAddressValidator.validateAndNormalize(recipient, "Recipient");
        String normalizedFrom = validateConfiguredFrom(emailProperties.from());
        String validatedSubject = validateRequiredText(subject, "Email subject", true);
        String validatedBody = validateRequiredText(plainTextBody, "Email body", false);

        JavaMailSender mailSender = resolveMailSender();

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(normalizedFrom);
        message.setTo(normalizedRecipient);
        message.setSubject(validatedSubject);
        message.setText(validatedBody);

        try {
            mailSender.send(message);
            log.info("Dispatched notification email via SMTP");
        } catch (MailException ex) {
            log.error("SMTP email delivery failed with {}: {}", ex.getClass().getSimpleName(), ex.getMessage());
            throw new EmailDeliveryException("Failed to deliver email via SMTP", ex);
        }
    }

    private JavaMailSender resolveMailSender() {
        JavaMailSender sender = directMailSender != null
                ? directMailSender
                : (mailSenderProvider != null ? mailSenderProvider.getIfAvailable() : null);
        if (sender == null) {
            throw new EmailDeliveryException("JavaMailSender is not configured; verify MAIL_HOST settings");
        }
        return sender;
    }

    private String validateConfiguredFrom(String from) {
        if (from == null || from.isBlank()) {
            throw new EmailDeliveryException("Sender email address (MAIL_FROM) must be configured when email is enabled");
        }
        try {
            return EmailAddressValidator.validateAndNormalize(from, "Sender");
        } catch (InvalidEmailRecipientException ex) {
            throw new EmailDeliveryException("Configured sender email address (MAIL_FROM) is invalid", ex);
        }
    }

    private String validateRequiredText(String value, String fieldName, boolean forbidLineBreaks) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        String trimmed = value.trim();
        if (forbidLineBreaks && EmailAddressValidator.containsLineBreak(trimmed)) {
            throw new IllegalArgumentException(fieldName + " must not contain line breaks");
        }
        return trimmed;
    }
}
