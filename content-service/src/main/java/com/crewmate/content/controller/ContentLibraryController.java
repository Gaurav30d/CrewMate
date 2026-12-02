package com.crewmate.content.controller;

import com.crewmate.content.dto.CreateLibraryItemRequest;
import com.crewmate.content.dto.LibraryItemResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.UpdateLibraryItemRequest;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.service.ContentLibraryService;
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
 * REST endpoints for managing the authenticated creator's Content Library.
 */
@RestController
@RequestMapping("/api/library")
public class ContentLibraryController {

    private final ContentLibraryService contentLibraryService;

    public ContentLibraryController(ContentLibraryService contentLibraryService) {
        this.contentLibraryService = contentLibraryService;
    }

    @PostMapping
    public ResponseEntity<LibraryItemResponse> saveItem(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateLibraryItemRequest request
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(contentLibraryService.saveItem(userId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<LibraryItemResponse>> listItems(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) ContentType contentType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.listItems(userId, contentType, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<LibraryItemResponse> getItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.getItem(userId, id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<LibraryItemResponse> updateItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateLibraryItemRequest request
    ) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.updateItem(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = extractUserId(jwt);
        contentLibraryService.deleteItem(userId, id);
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
