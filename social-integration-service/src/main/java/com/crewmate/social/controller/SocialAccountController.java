package com.crewmate.social.controller;

import com.crewmate.social.dto.SocialAccountResponse;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.security.JwtSubjectExtractor;
import com.crewmate.social.service.SocialAccountRefreshService;
import com.crewmate.social.service.SocialAccountService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Authenticated endpoints for loading and refreshing connected social accounts on the dashboard.
 */
@RestController
@RequestMapping("/api/integrations/accounts")
public class SocialAccountController {

    private final SocialAccountService socialAccountService;
    private final SocialAccountRefreshService socialAccountRefreshService;

    public SocialAccountController(
            SocialAccountService socialAccountService,
            SocialAccountRefreshService socialAccountRefreshService
    ) {
        this.socialAccountService = socialAccountService;
        this.socialAccountRefreshService = socialAccountRefreshService;
    }

    @GetMapping
    public ResponseEntity<List<SocialAccountResponse>> listAccounts(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "platform", required = false) SocialPlatform platform
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(socialAccountService.listAccounts(userId, platform));
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<SocialAccountResponse> getAccount(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID accountId
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(socialAccountService.getAccount(userId, accountId));
    }

    @PostMapping("/{accountId}/refresh")
    public ResponseEntity<SocialAccountResponse> refreshAccount(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID accountId
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(socialAccountRefreshService.refreshAccount(userId, accountId));
    }
}
