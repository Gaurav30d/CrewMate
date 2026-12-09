package com.crewmate.notification.dto;

import java.util.List;

/**
 * Stable paginated response wrapper for list endpoints.
 */
public record PagedResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {
}
