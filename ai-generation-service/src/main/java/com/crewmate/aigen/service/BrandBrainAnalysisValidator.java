package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.GeneratedBrandBrainAnalysis;
import com.crewmate.aigen.dto.GeneratedBrandBrainAttribute;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Validates and normalizes structured Gemini Brand Brain analysis responses
 * deterministically before any finding can reach internal persistence.
 */
@Component
public class BrandBrainAnalysisValidator {

    public static final int MAX_ATTRIBUTES = 25;
    public static final int MAX_SUMMARY_LENGTH = 2000;
    public static final int MAX_LABEL_LENGTH = 200;
    public static final int MAX_DESCRIPTION_LENGTH = 1000;
    public static final int MAX_EVIDENCE_SUMMARY_LENGTH = 500;
    public static final int MAX_LIMITATION_LENGTH = 500;

    static final String DEFAULT_METADATA_LIMITATION =
            "Analysis is based solely on supplied YouTube video titles, descriptions, durations, and publication metadata rather than video playback or transcripts.";

    private static final String SAFE_PROVIDER_ERROR =
            "Failed to generate valid Brand Brain analysis. Please try again later.";

    private static final Logger log = LoggerFactory.getLogger(BrandBrainAnalysisValidator.class);

    /**
     * Validates structured Gemini output against schema bounds, audience-hypothesis rules,
     * length limits, and the supplied set of eligible YouTube video IDs.
     */
    public GeneratedBrandBrainAnalysis validate(
            GeneratedBrandBrainAnalysis rawAnalysis,
            Set<String> eligibleVideoIds
    ) {
        Objects.requireNonNull(eligibleVideoIds, "Eligible video IDs set is required");
        if (rawAnalysis == null) {
            log.warn("Brand Brain analysis validation failed: reason=null_payload");
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        String summary = requireText(rawAnalysis.analysisSummary(), MAX_SUMMARY_LENGTH, "analysisSummary");

        List<GeneratedBrandBrainAttribute> rawAttributes = rawAnalysis.attributes();
        if (rawAttributes == null || rawAttributes.isEmpty() || rawAttributes.size() > MAX_ATTRIBUTES) {
            log.warn("Brand Brain analysis validation failed: field=attributes reason=invalid_count count={}",
                    rawAttributes != null ? rawAttributes.size() : 0);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        List<GeneratedBrandBrainAttribute> validatedAttributes = new ArrayList<>(rawAttributes.size());
        Set<AttributeKey> seenAttributeKeys = new HashSet<>();
        for (int i = 0; i < rawAttributes.size(); i++) {
            GeneratedBrandBrainAttribute validated = validateAttribute(rawAttributes.get(i), i, eligibleVideoIds);
            AttributeKey key = new AttributeKey(validated.type(), validated.label().toLowerCase(Locale.ROOT));
            if (!seenAttributeKeys.add(key)) {
                log.warn("Brand Brain analysis validation failed: field=attributes[{}] reason=duplicate_attribute type={}",
                        i, validated.type());
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            validatedAttributes.add(validated);
        }

        List<String> normalizedLimitations = normalizeLimitations(rawAnalysis.limitations());
        return new GeneratedBrandBrainAnalysis(summary, List.copyOf(validatedAttributes), normalizedLimitations);
    }

    private GeneratedBrandBrainAttribute validateAttribute(
            GeneratedBrandBrainAttribute item,
            int index,
            Set<String> eligibleVideoIds
    ) {
        if (item == null || item.type() == null || item.confidence() == null) {
            log.warn("Brand Brain analysis validation failed: field=attributes[{}] reason=null_required_field", index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        validateHypothesisRule(item, index);

        String label = requireText(item.label(), MAX_LABEL_LENGTH, "attributes[" + index + "].label");
        String description = requireText(item.description(), MAX_DESCRIPTION_LENGTH, "attributes[" + index + "].description");
        String evidenceSummary = requireText(
                item.evidenceSummary(), MAX_EVIDENCE_SUMMARY_LENGTH, "attributes[" + index + "].evidenceSummary"
        );
        List<String> validatedCitations = validateCitedVideoIds(item, index, eligibleVideoIds);

        return new GeneratedBrandBrainAttribute(
                item.type(),
                label,
                description,
                item.confidence(),
                item.hypothesis(),
                evidenceSummary,
                validatedCitations
        );
    }

    private void validateHypothesisRule(GeneratedBrandBrainAttribute item, int index) {
        if (item.type() == BrandBrainAttributeType.AUDIENCE_HYPOTHESIS && !item.hypothesis()) {
            log.warn("Brand Brain analysis validation failed: field=attributes[{}].hypothesis reason=audience_must_be_hypothesis",
                    index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        if (item.type() != BrandBrainAttributeType.AUDIENCE_HYPOTHESIS && item.hypothesis()) {
            log.warn("Brand Brain analysis validation failed: field=attributes[{}].hypothesis reason=non_audience_marked_hypothesis type={}",
                    index, item.type());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
    }

    private List<String> validateCitedVideoIds(
            GeneratedBrandBrainAttribute item,
            int index,
            Set<String> eligibleVideoIds
    ) {
        List<String> rawCited = item.citedVideoIds();
        if (rawCited == null) {
            log.warn("Brand Brain analysis validation failed: field=attributes[{}].citedVideoIds reason=null", index);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        Set<String> uniqueCited = new LinkedHashSet<>();
        for (String rawVideoId : rawCited) {
            String videoId = normalizeSingleLine(rawVideoId);
            if (videoId == null) {
                log.warn("Brand Brain analysis validation failed: field=attributes[{}].citedVideoIds reason=blank_id",
                        index);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            if (!eligibleVideoIds.contains(videoId)) {
                log.warn("Brand Brain analysis validation failed: field=attributes[{}].citedVideoIds reason=unknown_video_id",
                        index);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            if (!uniqueCited.add(videoId)) {
                log.warn("Brand Brain analysis validation failed: field=attributes[{}].citedVideoIds reason=duplicate_video_id",
                        index);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
        }

        if (uniqueCited.isEmpty()) {
            log.warn("Brand Brain analysis validation failed: field=attributes[{}].citedVideoIds reason=empty_citations type={}",
                    index, item.type());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        return List.copyOf(uniqueCited);
    }

    private List<String> normalizeLimitations(List<String> rawLimitations) {
        if (rawLimitations == null || rawLimitations.isEmpty()) {
            return List.of(DEFAULT_METADATA_LIMITATION);
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (int i = 0; i < rawLimitations.size(); i++) {
            String cleaned = normalizeSingleLine(rawLimitations.get(i));
            if (cleaned == null) {
                continue;
            }
            if (cleaned.length() > MAX_LIMITATION_LENGTH) {
                log.warn("Brand Brain analysis validation failed: field=limitations[{}] reason=exceeds_max_length", i);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            normalized.add(cleaned);
        }
        return normalized.isEmpty() ? List.of(DEFAULT_METADATA_LIMITATION) : List.copyOf(normalized);
    }

    private String requireText(String rawValue, int maxLength, String fieldName) {
        String normalized = normalizeSingleLine(rawValue);
        if (normalized == null) {
            log.warn("Brand Brain analysis validation failed: field={} reason=null_or_blank", fieldName);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        if (normalized.length() > maxLength) {
            log.warn("Brand Brain analysis validation failed: field={} reason=exceeds_max_length length={}",
                    fieldName, normalized.length());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        return normalized;
    }

    private String normalizeSingleLine(String rawValue) {
        if (rawValue == null) {
            return null;
        }
        String collapsed = rawValue.trim().replaceAll("\\s+", " ");
        return collapsed.isEmpty() ? null : collapsed;
    }

    private record AttributeKey(BrandBrainAttributeType type, String normalizedLabel) {
    }
}
