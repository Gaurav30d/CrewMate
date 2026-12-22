package com.crewmate.aigen.controller;

import com.crewmate.aigen.dto.AnalyzeBrandBrainRequest;
import com.crewmate.aigen.dto.AnalyzeBrandBrainResponse;
import com.crewmate.aigen.security.JwtSubjectExtractor;
import com.crewmate.aigen.service.BrandBrainAnalyzerService;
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
 * REST endpoint for analyzing a creator's connected YouTube channel to generate
 * and persist Brand Brain suggestions.
 */
@RestController
@RequestMapping("/api/generations")
public class BrandBrainAnalyzerController {

    private final BrandBrainAnalyzerService brandBrainAnalyzerService;

    public BrandBrainAnalyzerController(BrandBrainAnalyzerService brandBrainAnalyzerService) {
        this.brandBrainAnalyzerService = brandBrainAnalyzerService;
    }

    @PostMapping("/brand-brain/analyze")
    public ResponseEntity<AnalyzeBrandBrainResponse> analyzeBrandBrain(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AnalyzeBrandBrainRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        String bearerToken = JwtSubjectExtractor.extractBearerToken(jwt);
        return ResponseEntity.ok(brandBrainAnalyzerService.analyze(userId, request, bearerToken));
    }
}
