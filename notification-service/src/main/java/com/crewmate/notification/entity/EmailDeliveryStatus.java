package com.crewmate.notification.entity;

/**
 * Outbox lifecycle states for asynchronous email delivery.
 */
public enum EmailDeliveryStatus {
    PENDING,
    PROCESSING,
    SENT,
    FAILED
}
