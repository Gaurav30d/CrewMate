package com.crewmate.aigen.dto;

/**
 * Single generated content hook with a stable 1-based index and creative angle.
 */
public record HookItem(
        int index,
        String angle,
        String hook
) {
}
