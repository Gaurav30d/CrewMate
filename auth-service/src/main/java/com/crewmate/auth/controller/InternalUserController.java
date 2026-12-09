package com.crewmate.auth.controller;

import com.crewmate.auth.dto.InternalUserEmailResponse;
import com.crewmate.auth.service.AuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Internal-only controller exposing minimal user contact details to trusted CrewMate services.
 */
@RestController
@RequestMapping("/api/internal/users")
public class InternalUserController {

    private final AuthService authService;

    public InternalUserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/{userId}/email")
    public ResponseEntity<InternalUserEmailResponse> getUserEmail(@PathVariable UUID userId) {
        return ResponseEntity.ok(authService.getUserEmailById(userId));
    }
}
