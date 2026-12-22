package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.BrandBrainAttributeDto;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.BrandBrainReviewStatus;
import com.crewmate.aigen.dto.GeneratedIdeaCandidate;
import com.crewmate.aigen.dto.GeneratedIdeaItem;
import com.crewmate.aigen.dto.GeneratedIdeasPayload;
import com.crewmate.aigen.dto.IdeaVaultItemDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto.AnalyzedVideoDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deterministically validates structured Gemini ideation output against length limits,
 * requested cardinality, within-batch duplicates, Idea Vault / published-video collisions,
 * rejected Brand Brain exclusions, and active Brand Brain attribute grounding.
 */
@Component
public class IdeaGenerationValidator {

    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_CORE_CONCEPT_LENGTH = 500;
    public static final int MAX_DESCRIPTION_LENGTH = 1500;
    public static final int MAX_CONTENT_CATEGORY_LENGTH = 100;
    public static final int MAX_CONTENT_PILLAR_LENGTH = 150;
    public static final int MAX_TARGET_AUDIENCE_LENGTH = 300;
    public static final int MAX_OPENING_HOOK_ANGLE_LENGTH = 400;
    public static final int MAX_SUGGESTED_FORMAT_LENGTH = 100;
    public static final int MAX_FIT_RATIONALE_LENGTH = 500;
    public static final int MAX_RELATED_ATTRIBUTES = 5;
    public static final int MAX_LIMITATION_LENGTH = 500;

    static final String DEFAULT_IDEATION_LIMITATION =
            "Ideas are generated from supplied creator context and metadata without verifying unprovided analytics or external audience demographics.";

    private static final int MIN_TOKENS_FOR_OVERLAP_CHECK = 4;
    private static final double CONSERVATIVE_JACCARD_THRESHOLD = 0.80d;
    private static final Pattern NON_WORD_CHAR = Pattern.compile("[^\\p{L}\\p{Nd}]+");
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "how", "why", "what", "when", "your", "you",
            "from", "into", "that", "this", "are", "was", "were", "can", "will", "not",
            "about", "using", "use", "via", "part"
    );

    private static final String SAFE_PROVIDER_ERROR =
            "Failed to generate valid content ideas. Please try again later.";

    private static final Logger log = LoggerFactory.getLogger(IdeaGenerationValidator.class);

    public ValidatedIdeationResult validate(
            GeneratedIdeasPayload payload,
            int requestedIdeaCount,
            BrandBrainContextDto brandBrainContext,
            List<AnalyzedVideoDto> previouslyAnalyzedVideos,
            List<YouTubeVideoAnalyticsItemDto> freshPublishedVideos,
            List<IdeaVaultItemDto> existingIdeas
    ) {
        if (requestedIdeaCount < 1) {
            throw new IllegalArgumentException("requestedIdeaCount must be positive");
        }
        if (payload == null) {
            log.warn("Ideation validation failed: reason=null_payload");
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        List<GeneratedIdeaCandidate> rawIdeas = payload.ideas();
        if (rawIdeas == null || rawIdeas.isEmpty() || rawIdeas.size() != requestedIdeaCount) {
            log.warn("Ideation validation failed: field=ideas reason=invalid_count expected={} actual={}",
                    requestedIdeaCount, rawIdeas != null ? rawIdeas.size() : 0);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        Map<String, String> activeAttributeLabelsByKey = buildActiveAttributeMap(brandBrainContext);
        Set<String> rejectedAttributeKeys = buildRejectedAttributeKeys(brandBrainContext);
        VaultTitleIndex vaultTitleIndex = buildVaultTitleIndex(existingIdeas);
        Set<String> publishedVideoTitleKeys = buildPublishedVideoTitleKeys(
                previouslyAnalyzedVideos, freshPublishedVideos
        );

        Set<String> seenTitles = new HashSet<>();
        Set<String> seenCoreConcepts = new HashSet<>();
        List<GeneratedIdeaItem> validatedIdeas = new ArrayList<>(rawIdeas.size());

        for (int i = 0; i < rawIdeas.size(); i++) {
            GeneratedIdeaItem validated = validateIdea(
                    rawIdeas.get(i),
                    i,
                    activeAttributeLabelsByKey,
                    rejectedAttributeKeys,
                    vaultTitleIndex,
                    publishedVideoTitleKeys,
                    seenTitles,
                    seenCoreConcepts
            );
            validatedIdeas.add(validated);
        }

        List<String> limitations = normalizeLimitations(payload.limitations());
        return new ValidatedIdeationResult(List.copyOf(validatedIdeas), limitations);
    }

    private GeneratedIdeaItem validateIdea(
            GeneratedIdeaCandidate candidate,
            int index,
            Map<String, String> activeAttributeLabelsByKey,
            Set<String> rejectedAttributeKeys,
            VaultTitleIndex vaultTitleIndex,
            Set<String> publishedVideoTitleKeys,
            Set<String> seenTitles,
            Set<String> seenCoreConcepts
    ) {
        if (candidate == null || candidate.confidence() == null) {
            log.warn("Ideation validation failed: field=ideas[{}] reason=null_item_or_confidence", index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        String title = requireText(candidate.title(), MAX_TITLE_LENGTH, "ideas[" + index + "].title");
        String coreConcept = requireText(candidate.coreConcept(), MAX_CORE_CONCEPT_LENGTH,
                "ideas[" + index + "].coreConcept");
        String description = requireText(candidate.description(), MAX_DESCRIPTION_LENGTH,
                "ideas[" + index + "].description");
        String contentCategory = requireText(candidate.contentCategory(), MAX_CONTENT_CATEGORY_LENGTH,
                "ideas[" + index + "].contentCategory");
        String contentPillar = optionalText(candidate.contentPillar(), MAX_CONTENT_PILLAR_LENGTH,
                "ideas[" + index + "].contentPillar");
        String targetAudience = requireText(candidate.targetAudience(), MAX_TARGET_AUDIENCE_LENGTH,
                "ideas[" + index + "].targetAudience");
        String openingHookAngle = requireText(candidate.openingHookAngle(), MAX_OPENING_HOOK_ANGLE_LENGTH,
                "ideas[" + index + "].openingHookAngle");
        String suggestedFormat = requireText(candidate.suggestedFormat(), MAX_SUGGESTED_FORMAT_LENGTH,
                "ideas[" + index + "].suggestedFormat");
        String fitRationale = requireText(candidate.fitRationale(), MAX_FIT_RATIONALE_LENGTH,
                "ideas[" + index + "].fitRationale");

        List<String> relatedAttributes = validateRelatedAttributes(
                candidate.relatedBrandBrainAttributes(),
                index,
                activeAttributeLabelsByKey,
                rejectedAttributeKeys
        );

        String titleKey = normalizeKey(title);
        String conceptKey = normalizeKey(coreConcept);

        if (!seenTitles.add(titleKey)) {
            log.warn("Ideation validation failed: field=ideas[{}].title reason=duplicate_in_batch", index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        if (!seenCoreConcepts.add(conceptKey)) {
            log.warn("Ideation validation failed: field=ideas[{}].coreConcept reason=duplicate_in_batch", index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        if (vaultTitleIndex.matches(titleKey)) {
            log.warn("Ideation validation failed: field=ideas[{}].title reason=idea_vault_collision", index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        if (publishedVideoTitleKeys.contains(titleKey)) {
            log.warn("Ideation validation failed: field=ideas[{}].title reason=published_video_collision", index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        rejectIfExcludedTheme(titleKey, "title", index, rejectedAttributeKeys);
        rejectIfExcludedTheme(normalizeKey(contentCategory), "contentCategory", index, rejectedAttributeKeys);
        if (contentPillar != null) {
            rejectIfExcludedTheme(normalizeKey(contentPillar), "contentPillar", index, rejectedAttributeKeys);
        }

        return new GeneratedIdeaItem(
                title,
                coreConcept,
                description,
                contentCategory,
                contentPillar,
                targetAudience,
                openingHookAngle,
                suggestedFormat,
                fitRationale,
                relatedAttributes,
                candidate.confidence()
        );
    }

    private List<String> validateRelatedAttributes(
            List<String> rawRelated,
            int index,
            Map<String, String> activeAttributeLabelsByKey,
            Set<String> rejectedAttributeKeys
    ) {
        if (rawRelated == null || rawRelated.isEmpty()) {
            return List.of();
        }
        if (rawRelated.size() > MAX_RELATED_ATTRIBUTES) {
            log.warn("Ideation validation failed: field=ideas[{}].relatedBrandBrainAttributes reason=exceeds_max count={}",
                    index, rawRelated.size());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        if (activeAttributeLabelsByKey.isEmpty()) {
            log.warn("Ideation validation failed: field=ideas[{}].relatedBrandBrainAttributes reason=no_active_attributes_available",
                    index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        Set<String> canonicalLabels = new LinkedHashSet<>();
        for (String rawLabel : rawRelated) {
            String normalizedLine = normalizeSingleLine(rawLabel);
            if (normalizedLine == null) {
                log.warn("Ideation validation failed: field=ideas[{}].relatedBrandBrainAttributes reason=null_or_blank_entry",
                        index);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            String key = normalizedLine.toLowerCase(Locale.ROOT);
            if (rejectedAttributeKeys.contains(key)) {
                log.warn("Ideation validation failed: field=ideas[{}].relatedBrandBrainAttributes reason=rejected_attribute_referenced",
                        index);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            String canonicalActiveLabel = activeAttributeLabelsByKey.get(key);
            if (canonicalActiveLabel == null) {
                log.warn("Ideation validation failed: field=ideas[{}].relatedBrandBrainAttributes reason=ungrounded_attribute",
                        index);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            if (!canonicalLabels.add(canonicalActiveLabel)) {
                log.warn("Ideation validation failed: field=ideas[{}].relatedBrandBrainAttributes reason=duplicate_attribute",
                        index);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
        }
        return List.copyOf(canonicalLabels);
    }

    private void rejectIfExcludedTheme(
            String normalizedFieldKey,
            String fieldName,
            int index,
            Set<String> rejectedAttributeKeys
    ) {
        if (normalizedFieldKey != null && rejectedAttributeKeys.contains(normalizedFieldKey)) {
            log.warn("Ideation validation failed: field=ideas[{}].{} reason=rejected_theme_collision",
                    index, fieldName);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
    }

    private Map<String, String> buildActiveAttributeMap(BrandBrainContextDto context) {
        if (context == null || context.activeAttributes() == null) {
            return Map.of();
        }
        Map<String, String> map = new HashMap<>();
        List<String> cleanLabels = new ArrayList<>();
        for (BrandBrainAttributeDto attr : context.activeAttributes()) {
            if (attr == null) {
                continue;
            }
            if (attr.reviewStatus() != null
                    && attr.reviewStatus() != BrandBrainReviewStatus.ACCEPTED
                    && attr.reviewStatus() != BrandBrainReviewStatus.EDITED) {
                continue;
            }
            String cleanLabel = normalizeSingleLine(attr.label());
            if (cleanLabel != null) {
                cleanLabels.add(cleanLabel);
                map.putIfAbsent(cleanLabel.toLowerCase(Locale.ROOT), cleanLabel);
            }
        }
        for (String cleanLabel : cleanLabels) {
            String sanitizedAlias = sanitizePromptAlias(cleanLabel).toLowerCase(Locale.ROOT);
            map.putIfAbsent(sanitizedAlias, cleanLabel);
        }
        return map;
    }

    private Set<String> buildRejectedAttributeKeys(BrandBrainContextDto context) {
        if (context == null || context.excludedAttributes() == null) {
            return Set.of();
        }
        Set<String> rejected = new HashSet<>();
        for (BrandBrainAttributeDto attr : context.excludedAttributes()) {
            if (attr == null) {
                continue;
            }
            String key = normalizeKey(attr.label());
            if (key != null) {
                rejected.add(key);
                rejected.add(sanitizePromptAlias(key));
            }
        }
        return rejected;
    }

    private VaultTitleIndex buildVaultTitleIndex(List<IdeaVaultItemDto> existingIdeas) {
        if (existingIdeas == null || existingIdeas.isEmpty()) {
            return VaultTitleIndex.empty();
        }
        Set<String> exactTitleKeys = new HashSet<>();
        List<Set<String>> meaningfulTokenSets = new ArrayList<>();
        for (IdeaVaultItemDto idea : existingIdeas) {
            if (idea == null) {
                continue;
            }
            String key = normalizeKey(idea.title());
            if (key != null) {
                exactTitleKeys.add(key);
                Set<String> tokens = extractMeaningfulTokens(key);
                if (tokens.size() >= MIN_TOKENS_FOR_OVERLAP_CHECK) {
                    meaningfulTokenSets.add(tokens);
                }
            }
        }
        return new VaultTitleIndex(exactTitleKeys, meaningfulTokenSets);
    }

    private Set<String> buildPublishedVideoTitleKeys(
            List<AnalyzedVideoDto> previouslyAnalyzedVideos,
            List<YouTubeVideoAnalyticsItemDto> freshPublishedVideos
    ) {
        Set<String> keys = new HashSet<>();
        if (previouslyAnalyzedVideos != null) {
            for (AnalyzedVideoDto video : previouslyAnalyzedVideos) {
                if (video != null) {
                    String key = normalizeKey(video.videoTitle());
                    if (key != null) {
                        keys.add(key);
                    }
                }
            }
        }
        if (freshPublishedVideos != null) {
            for (YouTubeVideoAnalyticsItemDto video : freshPublishedVideos) {
                if (video != null) {
                    String key = normalizeKey(video.title());
                    if (key != null) {
                        keys.add(key);
                    }
                }
            }
        }
        return keys;
    }

    private List<String> normalizeLimitations(List<String> rawLimitations) {
        if (rawLimitations == null || rawLimitations.isEmpty()) {
            return List.of(DEFAULT_IDEATION_LIMITATION);
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (int i = 0; i < rawLimitations.size(); i++) {
            String cleaned = normalizeSingleLine(rawLimitations.get(i));
            if (cleaned == null) {
                continue;
            }
            if (cleaned.length() > MAX_LIMITATION_LENGTH) {
                log.warn("Ideation validation failed: field=limitations[{}] reason=exceeds_max_length", i);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            normalized.add(cleaned);
        }
        return normalized.isEmpty() ? List.of(DEFAULT_IDEATION_LIMITATION) : List.copyOf(normalized);
    }

    private String requireText(String rawValue, int maxLength, String fieldName) {
        String normalized = normalizeSingleLine(rawValue);
        if (normalized == null) {
            log.warn("Ideation validation failed: field={} reason=null_or_blank", fieldName);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        if (normalized.length() > maxLength) {
            log.warn("Ideation validation failed: field={} reason=exceeds_max_length length={}",
                    fieldName, normalized.length());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        return normalized;
    }

    private String optionalText(String rawValue, int maxLength, String fieldName) {
        String normalized = normalizeSingleLine(rawValue);
        if (normalized == null) {
            return null;
        }
        if (normalized.length() > maxLength) {
            log.warn("Ideation validation failed: field={} reason=exceeds_max_length length={}",
                    fieldName, normalized.length());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        return normalized;
    }

    private static String normalizeSingleLine(String rawValue) {
        if (rawValue == null) {
            return null;
        }
        String collapsed = rawValue.trim().replaceAll("\\s+", " ");
        return collapsed.isEmpty() ? null : collapsed;
    }

    private static String normalizeKey(String rawValue) {
        String normalized = normalizeSingleLine(rawValue);
        return normalized != null ? normalized.toLowerCase(Locale.ROOT) : null;
    }

    private static String sanitizePromptAlias(String value) {
        return value.replace("<", "[").replace(">", "]");
    }

    private static Set<String> extractMeaningfulTokens(String normalizedLowerTitle) {
        if (normalizedLowerTitle == null) {
            return Set.of();
        }
        String[] parts = NON_WORD_CHAR.split(normalizedLowerTitle);
        Set<String> tokens = new HashSet<>();
        for (String part : parts) {
            if (part.length() >= 3 && !STOP_WORDS.contains(part)) {
                tokens.add(part);
            }
        }
        return tokens;
    }

    private record VaultTitleIndex(Set<String> exactKeys, List<Set<String>> tokenSets) {

        static VaultTitleIndex empty() {
            return new VaultTitleIndex(Set.of(), List.of());
        }

        boolean matches(String normalizedTitleKey) {
            if (exactKeys.contains(normalizedTitleKey)) {
                return true;
            }
            if (tokenSets.isEmpty()) {
                return false;
            }
            Set<String> candidateTokens = extractMeaningfulTokens(normalizedTitleKey);
            if (candidateTokens.size() < MIN_TOKENS_FOR_OVERLAP_CHECK) {
                return false;
            }
            for (Set<String> existingTokens : tokenSets) {
                if (jaccardSimilarity(candidateTokens, existingTokens) >= CONSERVATIVE_JACCARD_THRESHOLD) {
                    return true;
                }
            }
            return false;
        }

        private static double jaccardSimilarity(Set<String> left, Set<String> right) {
            int intersection = 0;
            for (String token : left) {
                if (right.contains(token)) {
                    intersection++;
                }
            }
            int union = left.size() + right.size() - intersection;
            return union == 0 ? 0.0d : (double) intersection / union;
        }
    }

    /**
     * Validated, normalized ideation output ready for assembly into {@code GenerateIdeasResponse}.
     */
    public record ValidatedIdeationResult(
            List<GeneratedIdeaItem> ideas,
            List<String> limitations
    ) {
    }
}
