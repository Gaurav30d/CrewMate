package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.GenerateScriptRequest;
import com.crewmate.aigen.dto.GenerateScriptResponse;
import com.crewmate.aigen.dto.ScriptSection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates creator video scripts using Spring AI {@link ChatClient} backed by Google Gemini.
 */
@Service
public class ScriptGenerationService {

    private static final Logger log = LoggerFactory.getLogger(ScriptGenerationService.class);
    private static final String SAFE_PROVIDER_ERROR_MESSAGE = "Failed to generate script. Please try again later.";

    private final ChatClient chatClient;
    private final ScriptPromptBuilder promptBuilder;

    public ScriptGenerationService(ChatClient chatClient, ScriptPromptBuilder promptBuilder) {
        this.chatClient = chatClient;
        this.promptBuilder = promptBuilder;
    }

    public GenerateScriptResponse generateScript(GenerateScriptRequest request) {
        GeneratedScriptPayload payload;
        try {
            payload = chatClient.prompt()
                    .system(promptBuilder.buildSystemPrompt())
                    .user(promptBuilder.buildUserPrompt(request))
                    .call()
                    .entity(GeneratedScriptPayload.class);
        } catch (RuntimeException ex) {
            log.warn("Script generation provider call failed with exceptionType={}", ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE, ex);
        }

        List<ScriptSection> sections = normalizeSections(payload);
        if (sections.isEmpty()) {
            log.warn("Script generation returned an empty or unusable payload");
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }

        String title = normalizeText(payload.title(), request.idea());
        String hook = normalizeText(payload.hook(), request.hook());
        String callToAction = normalizeText(payload.callToAction(), null);
        if (callToAction == null) {
            log.warn("Script generation returned a blank callToAction");
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }

        int estimatedDuration = (payload.estimatedDurationSeconds() != null && payload.estimatedDurationSeconds() > 0)
                ? payload.estimatedDurationSeconds()
                : request.durationSeconds();

        return new GenerateScriptResponse(title, hook, sections, callToAction, estimatedDuration);
    }

    private List<ScriptSection> normalizeSections(GeneratedScriptPayload payload) {
        if (payload == null || payload.sections() == null) {
            return List.of();
        }

        List<ScriptSection> result = new ArrayList<>();
        for (GeneratedScriptSection candidate : payload.sections()) {
            if (candidate == null || candidate.spokenText() == null || candidate.spokenText().isBlank()) {
                continue;
            }
            int position = result.size() + 1;
            String label = normalizeText(candidate.label(), "Section " + position);
            String spokenText = candidate.spokenText().trim();
            String visualSuggestion = normalizeText(candidate.visualSuggestion(), null);
            result.add(new ScriptSection(label, spokenText, visualSuggestion));
        }

        return List.copyOf(result);
    }

    private String normalizeText(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    record GeneratedScriptPayload(
            String title,
            String hook,
            List<GeneratedScriptSection> sections,
            String callToAction,
            Integer estimatedDurationSeconds
    ) {
    }

    record GeneratedScriptSection(
            String label,
            String spokenText,
            String visualSuggestion
    ) {
    }
}
