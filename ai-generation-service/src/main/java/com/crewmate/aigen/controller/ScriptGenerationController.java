package com.crewmate.aigen.controller;

import com.crewmate.aigen.dto.GenerateScriptRequest;
import com.crewmate.aigen.dto.GenerateScriptResponse;
import com.crewmate.aigen.service.ScriptGenerationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoint for AI-assisted creator script generation.
 */
@RestController
@RequestMapping("/api/generations")
public class ScriptGenerationController {

    private final ScriptGenerationService scriptGenerationService;

    public ScriptGenerationController(ScriptGenerationService scriptGenerationService) {
        this.scriptGenerationService = scriptGenerationService;
    }

    @PostMapping("/scripts")
    public ResponseEntity<GenerateScriptResponse> generateScript(
            @Valid @RequestBody GenerateScriptRequest request
    ) {
        return ResponseEntity.ok(scriptGenerationService.generateScript(request));
    }
}
