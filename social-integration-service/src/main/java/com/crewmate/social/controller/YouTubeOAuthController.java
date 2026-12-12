package com.crewmate.social.controller;

import com.crewmate.social.dto.YouTubeOAuthConnectionResponse;
import com.crewmate.social.security.JwtSubjectExtractor;
import com.crewmate.social.service.YouTubeOAuthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

/**
 * Initiates Google OAuth 2.0 authorization for connecting a YouTube channel.
 */
@RestController
@RequestMapping("/api/integrations/youtube/oauth")
public class YouTubeOAuthController {

    private final YouTubeOAuthService youTubeOAuthService;

    public YouTubeOAuthController(YouTubeOAuthService youTubeOAuthService) {
        this.youTubeOAuthService = youTubeOAuthService;
    }

    @GetMapping("/authorize")
    public ResponseEntity<Void> authorize(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        URI authorizationUri = youTubeOAuthService.initiateAuthorization(userId);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(authorizationUri)
                .build();
    }

    @GetMapping("/callback")
    public ResponseEntity<YouTubeOAuthConnectionResponse> callback(
            @RequestParam(name = "code", required = false) String code,
            @RequestParam(name = "state", required = false) String state,
            @RequestParam(name = "error", required = false) String error
    ) {
        YouTubeOAuthConnectionResponse response = youTubeOAuthService.handleCallback(code, state, error);
        return ResponseEntity.ok(response);
    }
}
