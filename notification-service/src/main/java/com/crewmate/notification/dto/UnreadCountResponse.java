package com.crewmate.notification.dto;

/**
 * Response payload containing the authenticated user's unread notification count.
 */
public record UnreadCountResponse(long unreadCount) {
}
