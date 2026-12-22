package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.BrandBrainConfidence;
import com.crewmate.aigen.dto.GeneratedBrandBrainAnalysis;
import com.crewmate.aigen.dto.GeneratedBrandBrainAttribute;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrandBrainAnalysisValidatorTest {

    private static final Set<String> ELIGIBLE_VIDEO_IDS = Set.of("vid-1", "vid-2", "vid-3");
    private final BrandBrainAnalysisValidator validator = new BrandBrainAnalysisValidator();

    @Test
    void validatesAndNormalizesValidAnalysisIncludingWhitespaceAndEmptyLimitations() {
        GeneratedBrandBrainAnalysis raw = new GeneratedBrandBrainAnalysis(
                "  Channel covers   Java backend and engineering vlogs.  ",
                List.of(
                        new GeneratedBrandBrainAttribute(
                                BrandBrainAttributeType.PILLAR,
                                "  Backend   Architecture ",
                                "  Focuses on Spring Boot APIs and databases.  ",
                                BrandBrainConfidence.HIGH,
                                false,
                                "  Observed across vid-1 and vid-2 titles. ",
                                List.of(" vid-1 ", "vid-2")
                        ),
                        new GeneratedBrandBrainAttribute(
                                BrandBrainAttributeType.AUDIENCE_HYPOTHESIS,
                                "Early-Career Engineers",
                                "Hypothesis based on interview and backend topics.",
                                BrandBrainConfidence.LOW,
                                true,
                                "Suggested by placement and Spring Boot titles.",
                                List.of("vid-3")
                        ),
                        new GeneratedBrandBrainAttribute(
                                BrandBrainAttributeType.CONTENT_GAP,
                                "Deployment Walkthroughs",
                                "Metadata does not yet show production deployment guides alongside backend videos.",
                                BrandBrainConfidence.MEDIUM,
                                false,
                                "Inferred relative to Spring Boot coverage in vid-1.",
                                List.of("vid-1")
                        )
                ),
                List.of("   ", "")
        );

        GeneratedBrandBrainAnalysis validated = validator.validate(raw, ELIGIBLE_VIDEO_IDS);

        assertThat(validated.analysisSummary())
                .isEqualTo("Channel covers Java backend and engineering vlogs.");
        assertThat(validated.attributes()).hasSize(3);
        assertThat(validated.attributes().getFirst().label()).isEqualTo("Backend Architecture");
        assertThat(validated.attributes().getFirst().citedVideoIds()).containsExactly("vid-1", "vid-2");
        assertThat(validated.limitations())
                .containsExactly(BrandBrainAnalysisValidator.DEFAULT_METADATA_LIMITATION);
    }

    @Test
    void handlesNullAndValidLimitationsSafely() {
        GeneratedBrandBrainAnalysis withNullLimitations = new GeneratedBrandBrainAnalysis(
                "Valid summary",
                List.of(validAttribute(BrandBrainAttributeType.TONE_STYLE, "Practical", false, List.of("vid-1"))),
                null
        );
        assertThat(validator.validate(withNullLimitations, ELIGIBLE_VIDEO_IDS).limitations())
                .containsExactly(BrandBrainAnalysisValidator.DEFAULT_METADATA_LIMITATION);

        GeneratedBrandBrainAnalysis withUniqueLimitations = new GeneratedBrandBrainAnalysis(
                "Valid summary",
                List.of(validAttribute(BrandBrainAttributeType.TONE_STYLE, "Practical", false, List.of("vid-1"))),
                List.of("  Metadata only  ", "Metadata only", "  Limited to 20 uploads ")
        );
        assertThat(validator.validate(withUniqueLimitations, ELIGIBLE_VIDEO_IDS).limitations())
                .containsExactly("Metadata only", "Limited to 20 uploads");
    }

    @Test
    void rejectsNullResponseBlankSummaryAndInvalidAttributeCounts() {
        assertThatThrownBy(() -> validator.validate(null, ELIGIBLE_VIDEO_IDS))
                .isInstanceOf(AiGenerationException.class);

        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis("   ", List.of(validPillar()), List.of()),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);

        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis("Summary", List.of(), List.of()),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);

        List<GeneratedBrandBrainAttribute> twentySixAttributes = new ArrayList<>();
        for (int i = 0; i < 26; i++) {
            twentySixAttributes.add(validAttribute(
                    BrandBrainAttributeType.COVERED_TOPIC, "Topic " + i, false, List.of("vid-1")
            ));
        }
        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis("Summary", twentySixAttributes, List.of()),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);
    }

    @Test
    void rejectsNullEnumsBlankRequiredFieldsAndOversizedFields() {
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                null, "Label", "Desc", BrandBrainConfidence.HIGH, false, "Evidence", List.of("vid-1")
        ));
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                BrandBrainAttributeType.PILLAR, "Label", "Desc", null, false, "Evidence", List.of("vid-1")
        ));
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                BrandBrainAttributeType.PILLAR, "  ", "Desc", BrandBrainConfidence.HIGH, false, "Evidence", List.of("vid-1")
        ));
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                BrandBrainAttributeType.PILLAR, "Label", "  ", BrandBrainConfidence.HIGH, false, "Evidence", List.of("vid-1")
        ));
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                BrandBrainAttributeType.PILLAR, "Label", "Desc", BrandBrainConfidence.HIGH, false, " ", List.of("vid-1")
        ));
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                BrandBrainAttributeType.PILLAR, "a".repeat(201), "Desc", BrandBrainConfidence.HIGH, false, "Evidence", List.of("vid-1")
        ));
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                BrandBrainAttributeType.PILLAR, "Label", "a".repeat(1001), BrandBrainConfidence.HIGH, false, "Evidence", List.of("vid-1")
        ));
        assertInvalidAttribute(new GeneratedBrandBrainAttribute(
                BrandBrainAttributeType.PILLAR, "Label", "Desc", BrandBrainConfidence.HIGH, false, "a".repeat(501), List.of("vid-1")
        ));

        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis("a".repeat(2001), List.of(validPillar()), List.of()),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);
    }

    @Test
    void rejectsUnknownBlankNullOrDuplicateCitedVideoIds() {
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.PILLAR, "Label", false, null
        ));
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.PILLAR, "Label", false, List.of()
        ));
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.PILLAR, "Label", false, List.of("  ")
        ));
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.PILLAR, "Label", false, List.of("vid-1", "invented-id")
        ));
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.PILLAR, "Label", false, List.of("vid-1", "vid-1")
        ));
    }

    @Test
    void enforcesAudienceHypothesisFlagConsistency() {
        // AUDIENCE_HYPOTHESIS with hypothesis = false -> rejected
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.AUDIENCE_HYPOTHESIS, "Junior Devs", false, List.of("vid-1")
        ));
        // Non-audience type with hypothesis = true -> rejected
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.PILLAR, "Spring Boot", true, List.of("vid-1")
        ));
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.CONTENT_GAP, "Microservices", true, List.of("vid-1")
        ));
    }

    @Test
    void rejectsNormalizedDuplicateAttributesWithinSingleResponseButAllowsDistinctTypes() {
        // Exact duplicate
        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis(
                        "Summary",
                        List.of(
                                validAttribute(BrandBrainAttributeType.PILLAR, "Spring Boot", false, List.of("vid-1")),
                                validAttribute(BrandBrainAttributeType.PILLAR, "Spring Boot", false, List.of("vid-2"))
                        ),
                        List.of("Metadata only")
                ),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);

        // Case-only difference
        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis(
                        "Summary",
                        List.of(
                                validAttribute(BrandBrainAttributeType.PILLAR, "Spring Boot", false, List.of("vid-1")),
                                validAttribute(BrandBrainAttributeType.PILLAR, "spring boot", false, List.of("vid-2"))
                        ),
                        List.of("Metadata only")
                ),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);

        // Whitespace-only difference
        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis(
                        "Summary",
                        List.of(
                                validAttribute(BrandBrainAttributeType.PILLAR, "Spring Boot", false, List.of("vid-1")),
                                validAttribute(BrandBrainAttributeType.PILLAR, "  Spring   Boot  ", false, List.of("vid-2"))
                        ),
                        List.of("Metadata only")
                ),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);

        // Same label across different attribute types remains valid
        GeneratedBrandBrainAnalysis crossType = validator.validate(
                new GeneratedBrandBrainAnalysis(
                        "Summary",
                        List.of(
                                validAttribute(BrandBrainAttributeType.PILLAR, "Spring Boot", false, List.of("vid-1")),
                                validAttribute(BrandBrainAttributeType.COVERED_TOPIC, "Spring Boot", false, List.of("vid-2"))
                        ),
                        List.of("Metadata only")
                ),
                ELIGIBLE_VIDEO_IDS
        );
        assertThat(crossType.attributes()).hasSize(2);
    }

    @Test
    void enforcesStrictContentGapCitationsAndUnicodeBoundaries() {
        // CONTENT_GAP with valid cited video passes
        GeneratedBrandBrainAnalysis validGap = validator.validate(
                new GeneratedBrandBrainAnalysis(
                        "Summary",
                        List.of(validAttribute(
                                BrandBrainAttributeType.CONTENT_GAP,
                                "Production Kubernetes Deployment",
                                "Potential next topic building on existing Spring Boot coverage.",
                                false,
                                List.of("vid-1")
                        )),
                        List.of("Metadata only")
                ),
                ELIGIBLE_VIDEO_IDS
        );
        assertThat(validGap.attributes().getFirst().citedVideoIds()).containsExactly("vid-1");

        // CONTENT_GAP with empty citations rejected
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.CONTENT_GAP, "Production Kubernetes Deployment", false, List.of()
        ));

        // CONTENT_GAP with unknown video ID rejected
        assertInvalidAttribute(validAttribute(
                BrandBrainAttributeType.CONTENT_GAP, "Production Kubernetes Deployment", false, List.of("unknown-vid")
        ));

        // Exact max boundary checks: 25 attributes, 200 label, 1000 desc, 500 evidence, 2000 summary, 500 limitation
        List<GeneratedBrandBrainAttribute> twentyFiveAttributes = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            String suffix = String.format("%02d", i);
            String unicodeLabel = ("हिंदी Topic " + suffix + " " + "x".repeat(200)).substring(0, 200);
            twentyFiveAttributes.add(new GeneratedBrandBrainAttribute(
                    BrandBrainAttributeType.COVERED_TOPIC,
                    unicodeLabel,
                    "उदाहरण " + "d".repeat(993),
                    BrandBrainConfidence.MEDIUM,
                    false,
                    "e".repeat(500),
                    List.of("vid-1")
            ));
        }

        GeneratedBrandBrainAnalysis maxBoundary = validator.validate(
                new GeneratedBrandBrainAnalysis(
                        "s".repeat(2000),
                        twentyFiveAttributes,
                        List.of("l".repeat(500))
                ),
                ELIGIBLE_VIDEO_IDS
        );
        assertThat(maxBoundary.attributes()).hasSize(25);
        assertThat(maxBoundary.analysisSummary()).hasSize(2000);
        assertThat(maxBoundary.attributes().getFirst().label()).hasSize(200).startsWith("हिंदी Topic");
        assertThat(maxBoundary.limitations().getFirst()).hasSize(500);

        // Limitation length 501 rejected
        assertThatThrownBy(() -> validator.validate(
                new GeneratedBrandBrainAnalysis(
                        "Summary",
                        List.of(validPillar()),
                        List.of("l".repeat(501))
                ),
                ELIGIBLE_VIDEO_IDS
        )).isInstanceOf(AiGenerationException.class);
    }

    private void assertInvalidAttribute(GeneratedBrandBrainAttribute invalid) {
        GeneratedBrandBrainAnalysis payload = new GeneratedBrandBrainAnalysis(
                "Valid summary",
                List.of(invalid),
                List.of("Metadata only")
        );
        assertThatThrownBy(() -> validator.validate(payload, ELIGIBLE_VIDEO_IDS))
                .isInstanceOf(AiGenerationException.class);
    }

    private GeneratedBrandBrainAttribute validPillar() {
        return validAttribute(BrandBrainAttributeType.PILLAR, "Spring Boot", false, List.of("vid-1"));
    }

    private GeneratedBrandBrainAttribute validAttribute(
            BrandBrainAttributeType type,
            String label,
            boolean hypothesis,
            List<String> citedVideoIds
    ) {
        return validAttribute(
                type,
                label,
                "Grounded description based on video metadata.",
                hypothesis,
                citedVideoIds
        );
    }

    private GeneratedBrandBrainAttribute validAttribute(
            BrandBrainAttributeType type,
            String label,
            String description,
            boolean hypothesis,
            List<String> citedVideoIds
    ) {
        return new GeneratedBrandBrainAttribute(
                type,
                label,
                description,
                BrandBrainConfidence.MEDIUM,
                hypothesis,
                "Observed in video metadata.",
                citedVideoIds
        );
    }
}
