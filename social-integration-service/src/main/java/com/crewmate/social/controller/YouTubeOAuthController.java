package com.crewmate.social.controller;

import com.crewmate.social.config.OAuthResultProperties;
import com.crewmate.social.dto.OAuthAuthorizationUrlResponse;
import com.crewmate.social.security.JwtSubjectExtractor;
import com.crewmate.social.service.YouTubeOAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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

    private static final Logger log = LoggerFactory.getLogger(YouTubeOAuthController.class);

    private static final String RESULT_CONNECTED = "connected";
    private static final String RESULT_DENIED = "denied";
    private static final String RESULT_FAILED = "failed";

    private final YouTubeOAuthService youTubeOAuthService;
    private final OAuthResultProperties oauthResultProperties;

    public YouTubeOAuthController(
            YouTubeOAuthService youTubeOAuthService,
            OAuthResultProperties oauthResultProperties
    ) {
        this.youTubeOAuthService = youTubeOAuthService;
        this.oauthResultProperties = oauthResultProperties;
    }

    @GetMapping("/authorize")
    public ResponseEntity<Void> authorize(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        URI authorizationUri = youTubeOAuthService.initiateAuthorization(userId);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(authorizationUri)
                .build();
    }

    /**
     * Same as {@link #authorize(Jwt)} for browser clients, which cannot send a Bearer header on a page
     * navigation or read the target of a cross-origin redirect. POST because it creates a pending transaction.
     */
    @PostMapping("/authorization-url")
    public ResponseEntity<OAuthAuthorizationUrlResponse> createAuthorizationUrl(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        URI authorizationUri = youTubeOAuthService.initiateAuthorization(userId);
        return ResponseEntity.ok(new OAuthAuthorizationUrlResponse(authorizationUri.toString()));
    }

    @GetMapping("/callback")
    public ResponseEntity<?> callback(
            @RequestParam(name = "code", required = false) String code,
            @RequestParam(name = "state", required = false) String state,
            @RequestParam(name = "error", required = false) String error
    ) {
        if (!oauthResultProperties.isConfigured()) {
            return ResponseEntity.ok(youTubeOAuthService.handleCallback(code, state, error));
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(oauthResultProperties.forResult(completeConnection(code, state, error)))
                .build();
    }

    /** Reduces every outcome to a fixed word: no token, state or error detail reaches the redirect URL. */
    private String completeConnection(String code, String state, String error) {
        try {
            youTubeOAuthService.handleCallback(code, state, error);
            return RESULT_CONNECTED;
        } catch (RuntimeException ex) {
            boolean denied = error != null && !error.isBlank();
            log.warn("YouTube OAuth callback did not connect an account denied={} exceptionType={}",
                    denied, ex.getClass().getSimpleName());
            return denied ? RESULT_DENIED : RESULT_FAILED;
        }
    }
}
