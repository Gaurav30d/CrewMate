package com.crewmate.notification.service;

import com.crewmate.notification.exception.InvalidEmailRecipientException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

/**
 * Shared validator for email addresses used by both Auth lookup caching and SMTP sending.
 */
public final class EmailAddressValidator {

    private static final int MAX_EMAIL_LENGTH = 320;

    private EmailAddressValidator() {
    }

    public static String validateAndNormalize(String rawAddress, String role) {
        if (rawAddress == null || rawAddress.isBlank()) {
            throw new InvalidEmailRecipientException(role + " email address must not be blank");
        }
        String trimmed = rawAddress.trim();
        if (trimmed.length() > MAX_EMAIL_LENGTH || containsLineBreak(trimmed)) {
            throw new InvalidEmailRecipientException(role + " email address is invalid");
        }
        try {
            InternetAddress address = new InternetAddress(trimmed, true);
            address.validate();
            String parsed = address.getAddress();
            int atIndex = parsed != null ? parsed.indexOf('@') : -1;
            if (atIndex <= 0 || atIndex == parsed.length() - 1) {
                throw new InvalidEmailRecipientException(role + " email address is invalid");
            }
            String domain = parsed.substring(atIndex + 1);
            if (!domain.contains(".") || domain.startsWith(".") || domain.endsWith(".")) {
                throw new InvalidEmailRecipientException(role + " email address is invalid");
            }
            return parsed;
        } catch (AddressException ex) {
            throw new InvalidEmailRecipientException(role + " email address is invalid", ex);
        }
    }

    public static boolean containsLineBreak(String value) {
        return value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0;
    }
}
