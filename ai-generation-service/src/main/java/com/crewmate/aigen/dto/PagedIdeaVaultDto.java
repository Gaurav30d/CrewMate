package com.crewmate.aigen.dto;

import java.util.List;
import java.util.Objects;

/**
 * Paginated Idea Vault response deserialized from Content Service ({@code GET /api/ideas}).
 */
public record PagedIdeaVaultDto(
        List<IdeaVaultItemDto> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {
    public PagedIdeaVaultDto {
        content = content == null
                ? List.of()
                : content.stream().filter(Objects::nonNull).toList();
    }
}
