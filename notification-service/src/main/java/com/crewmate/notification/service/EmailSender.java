package com.crewmate.notification.service;

/**
 * Abstraction for sending plain-text notification emails.
 */
public interface EmailSender {

    void sendEmail(String recipient, String subject, String plainTextBody);
}
