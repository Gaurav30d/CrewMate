package com.crewmate.content.controller;

import com.crewmate.content.dto.IdeaRequest;
import com.crewmate.content.dto.IdeaResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.entity.IdeaStatus;
import com.crewmate.content.service.IdeaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for managing the authenticated creator's Idea Vault.
 */
@RestController
@RequestMapping("/api/ideas")
public class IdeaController {

    private final IdeaService ideaService;

    public IdeaController(IdeaService ideaService) {
        this.ideaService = ideaService;
    }

    @PostMapping
    public ResponseEntity<IdeaResponse> createIdea(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody IdeaRequest request
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(ideaService.createIdea(userId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<IdeaResponse>> listIdeas(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) IdeaStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.ok(ideaService.listIdeas(userId, status, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<IdeaResponse> getIdea(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.ok(ideaService.getIdea(userId, id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<IdeaResponse> updateIdea(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody IdeaRequest request
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.ok(ideaService.updateIdea(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteIdea(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = extractUserId(jwt);
        ideaService.deleteIdea(userId, id);
        return ResponseEntity.noContent().build();
    }

    private UUID extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new InsufficientAuthenticationException("Missing authentication token");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new InsufficientAuthenticationException("Invalid token subject", ex);
        }
    }
}
