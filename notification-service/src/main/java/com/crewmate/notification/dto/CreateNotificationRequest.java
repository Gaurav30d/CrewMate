package com.crewmate.notification.dto;

import com.crewmate.notification.entity.NotificationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Temporary request payload for creating notifications during Bruno testing prior to Kafka integration.
 */
public record CreateNotificationRequest(
        @NotBlank(message = "Title must not be blank")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,

        @NotBlank(message = "Message must not be blank")
        @Size(max = 2000, message = "Message must not exceed 2000 characters")
        String message,

        @NotNull(message = "Notification type is required")
        NotificationType type,

        UUID referenceId
) {
    public CreateNotificationRequest {
        title = title != null ? title.trim() : null;
        message = message != null ? message.trim() : null;
    }
}
