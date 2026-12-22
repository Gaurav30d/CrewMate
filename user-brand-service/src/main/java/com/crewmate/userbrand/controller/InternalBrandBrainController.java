package com.crewmate.userbrand.controller;

import com.crewmate.userbrand.common.exception.InvalidBrandBrainRequestException;
import com.crewmate.userbrand.dto.BrandBrainResponse;
import com.crewmate.userbrand.dto.SaveBrandBrainSnapshotRequest;
import com.crewmate.userbrand.service.BrandBrainService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Trusted internal-service endpoint for persisting analyzed Brand Brain snapshots
 * produced by AI Generation Service. Protected by {@code X-Internal-Secret}.
 */
@RestController
@RequestMapping("/api/internal/brand-brain")
public class InternalBrandBrainController {

    private final BrandBrainService brandBrainService;

    public InternalBrandBrainController(BrandBrainService brandBrainService) {
        this.brandBrainService = brandBrainService;
    }

    @PutMapping("/users/{userId}/snapshot")
    public ResponseEntity<BrandBrainResponse> saveAnalyzedSnapshot(
            @PathVariable UUID userId,
            @RequestHeader("X-Delegated-User-Id") UUID delegatedUserId,
            @Valid @RequestBody SaveBrandBrainSnapshotRequest request
    ) {
        if (!delegatedUserId.equals(userId)) {
            throw new InvalidBrandBrainRequestException("Delegated user ID does not match target userId");
        }
        return ResponseEntity.ok(brandBrainService.saveAnalyzedSnapshot(userId, request));
    }
}
