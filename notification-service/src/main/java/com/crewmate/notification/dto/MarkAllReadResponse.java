package com.crewmate.notification.dto;

/**
 * Response payload reporting how many notifications were marked as read.
 */
public record MarkAllReadResponse(int updatedCount) {
}
