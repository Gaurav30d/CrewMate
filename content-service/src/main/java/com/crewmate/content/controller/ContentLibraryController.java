package com.crewmate.content.controller;

import com.crewmate.content.dto.CreateLibraryItemRequest;
import com.crewmate.content.dto.LibraryItemResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.RepurposedLibraryItemResponse;
import com.crewmate.content.dto.SaveRepurposedDraftRequest;
import com.crewmate.content.dto.SaveRepurposedDraftsBatchRequest;
import com.crewmate.content.dto.SaveRepurposedDraftsBatchResponse;
import com.crewmate.content.dto.UpdateLibraryItemRequest;
import com.crewmate.content.dto.UpdateRepurposedDraftRequest;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.entity.RepurposedPlatform;
import com.crewmate.content.security.JwtSubjectExtractor;
import com.crewmate.content.service.ContentLibraryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * REST endpoints for managing the authenticated creator's Content Library and saved repurposed drafts.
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
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(contentLibraryService.saveItem(userId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<LibraryItemResponse>> listItems(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) ContentType contentType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.listItems(userId, contentType, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<LibraryItemResponse> getItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.getItem(userId, id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<LibraryItemResponse> updateItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateLibraryItemRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.updateItem(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        contentLibraryService.deleteItem(userId, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/repurposed")
    public ResponseEntity<RepurposedLibraryItemResponse> saveRepurposedDraft(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SaveRepurposedDraftRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(contentLibraryService.saveRepurposedDraft(userId, request));
    }

    @PostMapping("/repurposed/batch")
    public ResponseEntity<SaveRepurposedDraftsBatchResponse> saveRepurposedDraftsBatch(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SaveRepurposedDraftsBatchRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(contentLibraryService.saveRepurposedDraftsBatch(userId, request));
    }

    @GetMapping("/repurposed")
    public ResponseEntity<PagedResponse<RepurposedLibraryItemResponse>> listRepurposedDrafts(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) RepurposedPlatform platform,
            @RequestParam(required = false) UUID sourceLibraryItemId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(
                contentLibraryService.listRepurposedDrafts(userId, platform, sourceLibraryItemId, page, size)
        );
    }

    @GetMapping("/repurposed/{id}")
    public ResponseEntity<RepurposedLibraryItemResponse> getRepurposedDraft(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.getRepurposedDraft(userId, id));
    }

    @PutMapping("/repurposed/{id}")
    public ResponseEntity<RepurposedLibraryItemResponse> updateRepurposedDraft(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateRepurposedDraftRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(contentLibraryService.updateRepurposedDraft(userId, id, request));
    }

    @DeleteMapping("/repurposed/{id}")
    public ResponseEntity<Void> deleteRepurposedDraft(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        contentLibraryService.deleteRepurposedDraft(userId, id);
        return ResponseEntity.noContent().build();
    }
}
