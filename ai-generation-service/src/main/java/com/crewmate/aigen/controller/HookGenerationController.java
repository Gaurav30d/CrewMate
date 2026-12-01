package com.crewmate.aigen.controller;

import com.crewmate.aigen.dto.GenerateHooksRequest;
import com.crewmate.aigen.dto.GenerateHooksResponse;
import com.crewmate.aigen.service.HookGenerationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for AI-assisted content generation.
 */
@RestController
@RequestMapping("/api/generations")
public class HookGenerationController {

    private final HookGenerationService hookGenerationService;

    public HookGenerationController(HookGenerationService hookGenerationService) {
        this.hookGenerationService = hookGenerationService;
    }

    @PostMapping("/hooks")
    public ResponseEntity<GenerateHooksResponse> generateHooks(
            @Valid @RequestBody GenerateHooksRequest request
    ) {
        return ResponseEntity.ok(hookGenerationService.generateHooks(request));
    }
}
