package com.crewmate.userbrand.controller;

import com.crewmate.userbrand.dto.BrandBrainAttributeResponse;
import com.crewmate.userbrand.dto.BrandBrainContextResponse;
import com.crewmate.userbrand.dto.BrandBrainResponse;
import com.crewmate.userbrand.dto.CreateManualBrandBrainAttributeRequest;
import com.crewmate.userbrand.dto.ReviewBrandBrainAttributeRequest;
import com.crewmate.userbrand.security.JwtSubjectExtractor;
import com.crewmate.userbrand.service.BrandBrainService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Authenticated creator endpoints for inspecting and curating their Brand Brain.
 */
@RestController
@RequestMapping("/api/brand-brain")
public class BrandBrainController {

    private final BrandBrainService brandBrainService;
    private final JwtSubjectExtractor jwtSubjectExtractor;

    public BrandBrainController(
            BrandBrainService brandBrainService,
            JwtSubjectExtractor jwtSubjectExtractor
    ) {
        this.brandBrainService = brandBrainService;
        this.jwtSubjectExtractor = jwtSubjectExtractor;
    }

    @GetMapping
    public ResponseEntity<BrandBrainResponse> getBrandBrain(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = jwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(brandBrainService.getBrandBrain(userId));
    }

    @GetMapping("/context")
    public ResponseEntity<BrandBrainContextResponse> getBrandBrainContext(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = jwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(brandBrainService.getEffectiveContext(userId));
    }

    @PatchMapping("/items/{itemId}")
    public ResponseEntity<BrandBrainAttributeResponse> reviewAttribute(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID itemId,
            @Valid @RequestBody ReviewBrandBrainAttributeRequest request
    ) {
        UUID userId = jwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(brandBrainService.reviewAttribute(userId, itemId, request));
    }

    @PostMapping("/items")
    public ResponseEntity<BrandBrainAttributeResponse> createManualAttribute(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateManualBrandBrainAttributeRequest request
    ) {
        UUID userId = jwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(brandBrainService.createManualAttribute(userId, request));
    }
}
