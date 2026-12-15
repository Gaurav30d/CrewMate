package com.crewmate.aigen.controller;

import com.crewmate.aigen.dto.PerformanceCoachRequest;
import com.crewmate.aigen.dto.PerformanceCoachResponse;
import com.crewmate.aigen.security.JwtSubjectExtractor;
import com.crewmate.aigen.service.PerformanceCoachService;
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
 * REST endpoint for generating grounded AI Performance Coach reports from creator analytics.
 */
@RestController
@RequestMapping("/api/generations")
public class PerformanceCoachController {

    private final PerformanceCoachService performanceCoachService;

    public PerformanceCoachController(PerformanceCoachService performanceCoachService) {
        this.performanceCoachService = performanceCoachService;
    }

    @PostMapping("/performance-coach")
    public ResponseEntity<PerformanceCoachResponse> analyzePerformance(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody PerformanceCoachRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        String bearerToken = JwtSubjectExtractor.extractBearerToken(jwt);
        return ResponseEntity.ok(performanceCoachService.analyzePerformance(userId, request, bearerToken));
    }
}
