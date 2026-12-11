package com.crewmate.aigen.controller;

import com.crewmate.aigen.dto.RepurposeContentRequest;
import com.crewmate.aigen.dto.RepurposeContentResponse;
import com.crewmate.aigen.service.RepurposeGenerationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoint for repurposing existing creator content into platform-specific formats.
 */
@RestController
@RequestMapping("/api/generations")
public class RepurposeGenerationController {

    private final RepurposeGenerationService repurposeGenerationService;

    public RepurposeGenerationController(RepurposeGenerationService repurposeGenerationService) {
        this.repurposeGenerationService = repurposeGenerationService;
    }

    @PostMapping("/repurpose")
    public ResponseEntity<RepurposeContentResponse> repurposeContent(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RepurposeContentRequest request
    ) {
        if (jwt == null || jwt.getTokenValue() == null || jwt.getTokenValue().isBlank()) {
            throw new InsufficientAuthenticationException("Missing authentication token");
        }
        return ResponseEntity.ok(repurposeGenerationService.repurpose(request, jwt.getTokenValue()));
    }
}
