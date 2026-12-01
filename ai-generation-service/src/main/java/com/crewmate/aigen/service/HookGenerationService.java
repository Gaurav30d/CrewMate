package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.GenerateHooksRequest;
import com.crewmate.aigen.dto.GenerateHooksResponse;
import com.crewmate.aigen.dto.HookItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Generates creator hooks using Spring AI {@link ChatClient} backed by Google Gemini.
 */
@Service
public class HookGenerationService {

    private static final Logger log = LoggerFactory.getLogger(HookGenerationService.class);
    private static final String SAFE_PROVIDER_ERROR_MESSAGE = "Failed to generate hooks. Please try again later.";

    private final ChatClient chatClient;
    private final HookPromptBuilder promptBuilder;

    public HookGenerationService(ChatClient chatClient, HookPromptBuilder promptBuilder) {
        this.chatClient = chatClient;
        this.promptBuilder = promptBuilder;
    }

    public GenerateHooksResponse generateHooks(GenerateHooksRequest request) {
        GeneratedHooksPayload payload;
        try {
            payload = chatClient.prompt()
                    .system(promptBuilder.buildSystemPrompt())
                    .user(promptBuilder.buildUserPrompt(request))
                    .call()
                    .entity(GeneratedHooksPayload.class);
        } catch (RuntimeException ex) {
            log.warn("Hook generation provider call failed with exceptionType={}", ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE, ex);
        }

        List<HookItem> normalizedHooks = normalizeHooks(payload, request.hookCount());
        if (normalizedHooks.isEmpty()) {
            log.warn("Hook generation returned an empty or unusable payload");
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }

        return new GenerateHooksResponse(
                request.language(),
                request.hookCount(),
                normalizedHooks
        );
    }

    private List<HookItem> normalizeHooks(GeneratedHooksPayload payload, int requestedCount) {
        if (payload == null || payload.hooks() == null) {
            return List.of();
        }

        List<HookItem> result = new ArrayList<>();
        Set<String> seenHooks = new HashSet<>();

        for (GeneratedHookCandidate candidate : payload.hooks()) {
            if (result.size() >= requestedCount) {
                break;
            }
            if (candidate == null || candidate.hook() == null || candidate.hook().isBlank()) {
                continue;
            }
            String trimmedHook = candidate.hook().trim();
            String dedupKey = trimmedHook.toLowerCase(Locale.ROOT);
            if (!seenHooks.add(dedupKey)) {
                continue;
            }

            int index = result.size() + 1;
            String angle = (candidate.angle() == null || candidate.angle().isBlank())
                    ? "Angle " + index
                    : candidate.angle().trim();

            result.add(new HookItem(index, angle, trimmedHook));
        }

        return List.copyOf(result);
    }

    record GeneratedHooksPayload(List<GeneratedHookCandidate> hooks) {
    }

    record GeneratedHookCandidate(String angle, String hook) {
    }
}
