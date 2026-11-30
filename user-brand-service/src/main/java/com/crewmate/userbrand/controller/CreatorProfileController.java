package com.crewmate.userbrand.controller;

import com.crewmate.userbrand.dto.CreatorProfileRequest;
import com.crewmate.userbrand.dto.CreatorProfileResponse;
import com.crewmate.userbrand.service.CreatorProfileService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for managing the authenticated creator's profile and brand preferences.
 */
@RestController
@RequestMapping("/api/profiles")
public class CreatorProfileController {

    private final CreatorProfileService creatorProfileService;

    public CreatorProfileController(CreatorProfileService creatorProfileService) {
        this.creatorProfileService = creatorProfileService;
    }

    @PutMapping("/me")
    public ResponseEntity<CreatorProfileResponse> upsertMyProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreatorProfileRequest request
    ) {
        UUID userId = extractUserId(jwt);
        CreatorProfileService.UpsertResult result = creatorProfileService.upsertProfile(userId, request);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.profile());
    }

    @GetMapping("/me")
    public ResponseEntity<CreatorProfileResponse> getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = extractUserId(jwt);
        return ResponseEntity.ok(creatorProfileService.getProfile(userId));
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

