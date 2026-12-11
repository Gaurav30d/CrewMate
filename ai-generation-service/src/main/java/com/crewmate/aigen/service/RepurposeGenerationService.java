package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.LibrarySourceItemDto;
import com.crewmate.aigen.dto.RepurposeContentRequest;
import com.crewmate.aigen.dto.RepurposeContentResponse;
import com.crewmate.aigen.dto.RepurposeTargetPlatform;
import com.crewmate.aigen.dto.RepurposedOutput;
import com.crewmate.aigen.dto.ScriptSection;
import com.crewmate.aigen.dto.SourceContentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates source-content resolution, prompt construction, Gemini structured output generation,
 * and strict per-platform validation for content repurposing.
 */
@Service
public class RepurposeGenerationService {

    private static final Logger log = LoggerFactory.getLogger(RepurposeGenerationService.class);
    private static final String SAFE_PROVIDER_ERROR_MESSAGE =
            "Failed to repurpose content. Please try again later.";

    private final ContentLibraryClient contentLibraryClient;
    private final ChatClient chatClient;
    private final RepurposePromptBuilder promptBuilder;

    public RepurposeGenerationService(
            ContentLibraryClient contentLibraryClient,
            ChatClient chatClient,
            RepurposePromptBuilder promptBuilder
    ) {
        this.contentLibraryClient = contentLibraryClient;
        this.chatClient = chatClient;
        this.promptBuilder = promptBuilder;
    }

    /**
     * Resolves source content and generates platform-specific repurposed outputs via Gemini.
     */
    public RepurposeContentResponse repurpose(RepurposeContentRequest request, String bearerToken) {
        ResolvedSourceContent source = resolveSource(request, bearerToken);

        GeneratedRepurposePayload payload;
        try {
            payload = chatClient.prompt()
                    .system(promptBuilder.buildSystemPrompt())
                    .user(promptBuilder.buildUserPrompt(request, source))
                    .call()
                    .entity(GeneratedRepurposePayload.class);
        } catch (RuntimeException ex) {
            log.warn("Content repurposing provider call failed with exceptionType={}", ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE, ex);
        }

        List<RepurposedOutput> outputs = validateAndOrderOutputs(payload, request.targetPlatforms());
        return new RepurposeContentResponse(
                source.libraryItemId(),
                source.sourceType(),
                source.title(),
                request.language(),
                outputs
        );
    }

    public ResolvedSourceContent resolveSource(RepurposeContentRequest request, String bearerToken) {
        if (request.libraryItemId() != null) {
            LibrarySourceItemDto item = contentLibraryClient.fetchLibraryItem(request.libraryItemId(), bearerToken);
            String title = normalizeOptional(item.title());
            return new ResolvedSourceContent(
                    item.id(),
                    mapContentType(item.contentType()),
                    title,
                    item.content().trim()
            );
        }

        return new ResolvedSourceContent(
                null,
                request.sourceType(),
                request.sourceTitle(),
                request.sourceContent()
        );
    }

    private List<RepurposedOutput> validateAndOrderOutputs(
            GeneratedRepurposePayload payload,
            List<RepurposeTargetPlatform> requestedPlatforms
    ) {
        if (payload == null || payload.outputs() == null || payload.outputs().isEmpty()) {
            log.warn("Content repurposing validation failed: field=outputs reason=empty_or_null requestedPlatformCount={}",
                    requestedPlatforms.size());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }

        Set<RepurposeTargetPlatform> requestedSet = new HashSet<>(requestedPlatforms);
        Map<RepurposeTargetPlatform, RepurposedOutput> byPlatform = new EnumMap<>(RepurposeTargetPlatform.class);

        for (GeneratedPlatformOutput candidate : payload.outputs()) {
            if (candidate == null || candidate.platform() == null) {
                log.warn("Content repurposing validation failed: platform=unknown field=platform reason=null_or_missing");
                throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
            }
            RepurposeTargetPlatform platform = candidate.platform();
            if (!requestedSet.contains(platform)) {
                log.warn("Content repurposing validation failed: platform={} field=platform reason=unrequested", platform);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
            }
            if (byPlatform.containsKey(platform)) {
                log.warn("Content repurposing validation failed: platform={} field=platform reason=duplicate", platform);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
            }
            byPlatform.put(platform, validateAndNormalizeOutput(candidate));
        }

        if (byPlatform.size() != requestedPlatforms.size()) {
            List<RepurposeTargetPlatform> missingPlatforms = requestedPlatforms.stream()
                    .filter(platform -> !byPlatform.containsKey(platform))
                    .toList();
            log.warn("Content repurposing validation failed: field=outputs reason=missing_platforms missingPlatforms={} expectedCount={} actualCount={}",
                    missingPlatforms, requestedPlatforms.size(), byPlatform.size());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }

        List<RepurposedOutput> orderedOutputs = new ArrayList<>(requestedPlatforms.size());
        for (RepurposeTargetPlatform platform : requestedPlatforms) {
            orderedOutputs.add(byPlatform.get(platform));
        }
        return List.copyOf(orderedOutputs);
    }

    private RepurposedOutput validateAndNormalizeOutput(GeneratedPlatformOutput candidate) {
        RepurposeTargetPlatform platform = candidate.platform();
        String hook = requireNonBlank(candidate.hook(), platform, "hook");
        String callToAction = requireNonBlank(candidate.callToAction(), platform, "callToAction");
        List<String> hashtags = normalizeHashtags(candidate.hashtags());

        return switch (platform) {
            case INSTAGRAM_REEL, YOUTUBE_SHORT -> validateVideoOutput(platform, candidate, hook, callToAction, hashtags);
            case LINKEDIN_POST, INSTAGRAM_CAPTION -> validateWrittenOutput(platform, candidate, hook, callToAction, hashtags);
        };
    }

    private RepurposedOutput validateVideoOutput(
            RepurposeTargetPlatform platform,
            GeneratedPlatformOutput candidate,
            String hook,
            String callToAction,
            List<String> hashtags
    ) {
        String title = requireNonBlank(candidate.title(), platform, "title");
        List<ScriptSection> sections = normalizeSections(candidate.sections());
        if (sections.isEmpty()) {
            log.warn("Content repurposing validation failed: platform={} field=sections reason=empty_or_no_spoken_text",
                    platform);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }
        Integer duration = candidate.estimatedDurationSeconds();
        if (duration == null || duration <= 0) {
            log.warn("Content repurposing validation failed: platform={} field=estimatedDurationSeconds reason=null_or_non_positive value={}",
                    platform, duration);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }
        String caption = normalizeOptional(candidate.caption());

        return new RepurposedOutput(
                platform,
                title,
                hook,
                sections,
                null,
                caption,
                callToAction,
                hashtags,
                duration
        );
    }

    private RepurposedOutput validateWrittenOutput(
            RepurposeTargetPlatform platform,
            GeneratedPlatformOutput candidate,
            String hook,
            String callToAction,
            List<String> hashtags
    ) {
        String title = normalizeOptional(candidate.title());
        String body = requireNonBlank(candidate.body(), platform, "body");

        return new RepurposedOutput(
                platform,
                title,
                hook,
                List.of(),
                body,
                null,
                callToAction,
                hashtags,
                null
        );
    }

    private String requireNonBlank(String value, RepurposeTargetPlatform platform, String fieldName) {
        String normalized = normalizeOptional(value);
        if (normalized == null) {
            log.warn("Content repurposing validation failed: platform={} field={} reason=null_or_blank",
                    platform, fieldName);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR_MESSAGE);
        }
        return normalized;
    }

    private List<ScriptSection> normalizeSections(List<GeneratedScriptSection> rawSections) {
        if (rawSections == null || rawSections.isEmpty()) {
            return List.of();
        }
        List<ScriptSection> normalized = new ArrayList<>(rawSections.size());
        for (GeneratedScriptSection candidate : rawSections) {
            if (candidate == null) {
                continue;
            }
            String spokenText = normalizeOptional(candidate.spokenText());
            if (spokenText == null) {
                continue;
            }
            int position = normalized.size() + 1;
            String label = normalizeOptional(candidate.label());
            if (label == null) {
                label = "Section " + position;
            }
            String visualSuggestion = normalizeOptional(candidate.visualSuggestion());
            normalized.add(new ScriptSection(label, spokenText, visualSuggestion));
        }
        return List.copyOf(normalized);
    }

    private List<String> normalizeHashtags(List<String> rawHashtags) {
        if (rawHashtags == null || rawHashtags.isEmpty()) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>(rawHashtags.size());
        for (String tag : rawHashtags) {
            String trimmed = normalizeOptional(tag);
            if (trimmed != null) {
                normalized.add(trimmed);
            }
        }
        return List.copyOf(normalized);
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private SourceContentType mapContentType(String rawContentType) {
        if (rawContentType == null || rawContentType.isBlank()) {
            return SourceContentType.OTHER;
        }
        try {
            return SourceContentType.valueOf(rawContentType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return SourceContentType.OTHER;
        }
    }

    public record ResolvedSourceContent(
            UUID libraryItemId,
            SourceContentType sourceType,
            String title,
            String content
    ) {
    }

    record GeneratedRepurposePayload(
            @ToolParam(required = true, description = "List containing exactly one repurposed output per requested target platform")
            List<GeneratedPlatformOutput> outputs
    ) {
    }

    record GeneratedPlatformOutput(
            @ToolParam(required = true, description = "Requested destination platform")
            RepurposeTargetPlatform platform,

            @ToolParam(required = true, description = "Required non-empty title; must never be null or blank for INSTAGRAM_REEL or YOUTUBE_SHORT")
            String title,

            @ToolParam(required = true, description = "Required non-empty opening hook")
            String hook,

            @ToolParam(required = true, description = "Non-empty ordered script sections for INSTAGRAM_REEL and YOUTUBE_SHORT; empty array [] for written posts")
            List<GeneratedScriptSection> sections,

            @ToolParam(required = false, description = "Written post body for LINKEDIN_POST or INSTAGRAM_CAPTION; null for video platforms")
            String body,

            @ToolParam(required = false, description = "Companion caption for INSTAGRAM_REEL or YOUTUBE_SHORT; null for written posts")
            String caption,

            @ToolParam(required = true, description = "Required non-empty call to action")
            String callToAction,

            @ToolParam(required = true, description = "Relevant hashtags list")
            List<String> hashtags,

            @ToolParam(required = false, description = "Positive estimated duration in seconds for INSTAGRAM_REEL or YOUTUBE_SHORT; null for written posts")
            Integer estimatedDurationSeconds
    ) {
    }

    record GeneratedScriptSection(
            @ToolParam(required = true, description = "Section label such as Opening, Main Point, or Takeaway")
            String label,

            @ToolParam(required = true, description = "Spoken dialogue for this section")
            String spokenText,

            @ToolParam(required = false, description = "Visual or on-screen text suggestion")
            String visualSuggestion
    ) {
    }
}
