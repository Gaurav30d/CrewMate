package com.crewmate.aigen.controller;

import com.crewmate.aigen.dto.GenerateIdeasRequest;
import com.crewmate.aigen.dto.GenerateIdeasResponse;
import com.crewmate.aigen.security.JwtSubjectExtractor;
import com.crewmate.aigen.service.IdeaGenerationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoint for generating personalized content ideas grounded in creator context.
 */
@RestController
@RequestMapping("/api/generations")
public class IdeaGenerationController {

    private final IdeaGenerationService ideaGenerationService;

    public IdeaGenerationController(IdeaGenerationService ideaGenerationService) {
        this.ideaGenerationService = ideaGenerationService;
    }

    @PostMapping("/ideas")
    public ResponseEntity<GenerateIdeasResponse> generateIdeas(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody GenerateIdeasRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        String bearerToken = JwtSubjectExtractor.extractBearerToken(jwt);
        return ResponseEntity.ok(ideaGenerationService.generateIdeas(userId, request, bearerToken));
    }
}
