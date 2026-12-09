package com.crewmate.content.entity;

/**
 * Lifecycle states for a transactional outbox event awaiting Kafka publication.
 */
public enum OutboxStatus {
    PENDING,
    PROCESSING,
    PUBLISHED,
    FAILED
}
