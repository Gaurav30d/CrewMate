package com.crewmate.aigen.dto;

import java.util.List;

/**
 * Safe response payload containing generated hooks.
 */
public record GenerateHooksResponse(
        String language,
        int requestedCount,
        List<HookItem> hooks
) {
}
