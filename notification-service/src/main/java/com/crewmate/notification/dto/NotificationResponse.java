package com.crewmate.notification.dto;

import com.crewmate.notification.entity.NotificationType;

import java.time.Instant;
import java.util.UUID;

/**
 * Safe response payload representing a user notification.
 */
public record NotificationResponse(
        UUID id,
        UUID userId,
        String title,
        String message,
        NotificationType type,
        UUID referenceId,
        boolean read,
        Instant createdAt,
        Instant readAt
) {
}
