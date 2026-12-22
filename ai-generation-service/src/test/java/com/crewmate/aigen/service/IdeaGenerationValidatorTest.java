package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.BrandBrainAttributeDto;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.BrandBrainConfidence;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.BrandBrainReviewStatus;
import com.crewmate.aigen.dto.BrandBrainSource;
import com.crewmate.aigen.dto.GeneratedIdeaCandidate;
import com.crewmate.aigen.dto.GeneratedIdeasPayload;
import com.crewmate.aigen.dto.IdeaVaultItemDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto.AnalyzedVideoDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdeaGenerationValidatorTest {

    private final IdeaGenerationValidator validator = new IdeaGenerationValidator();

    @Test
    void validatesAndNormalizesValidIdeasCanonicalizesAttributesAndFallsBackLimitations() {
        BrandBrainContextDto context = contextWith(
                List.of(
                        attr(BrandBrainAttributeType.PILLAR, "Backend Architecture", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.TONE_STYLE, "Code-First Practical", BrandBrainReviewStatus.EDITED)
                ),
                List.of(
                        attr(BrandBrainAttributeType.CONTENT_GAP, "Crypto Hype", BrandBrainReviewStatus.REJECTED)
                )
        );

        GeneratedIdeasPayload payload = new GeneratedIdeasPayload(
                List.of(
                        new GeneratedIdeaCandidate(
                                "  MySQL   Outbox Concurrency Deep Dive ",
                                "  Using SKIP LOCKED safely across multiple Spring Boot workers. ",
                                "  1. Lock contention problem\n2. Lease recovery\n3. Integration test ",
                                "  System   Design ",
                                "   ",
                                "  Mid-level Java backend developers ",
                                "  Why polling without SKIP LOCKED silently double-publishes Kafka events ",
                                "  Deep-Dive Video ",
                                "  Builds directly on the creator's Backend Architecture pillar. ",
                                List.of("  backend architecture ", "CODE-FIRST   PRACTICAL"),
                                BrandBrainConfidence.HIGH
                        ),
                        new GeneratedIdeaCandidate(
                                "Zero-Downtime Flyway Migrations",
                                "Expand-and-contract schema rollouts in production MySQL.",
                                "Walk through two-phase column renames and backfill verification.",
                                "Database Engineering",
                                "Database Reliability",
                                "Backend engineers maintaining production SQL databases",
                                "One migration lock took down checkout for 12 minutes.",
                                "Case Study",
                                "Complements backend reliability topics without repeating existing videos.",
                                List.of("Backend Architecture"),
                                BrandBrainConfidence.MEDIUM
                        )
                ),
                List.of("   ", "")
        );

        IdeaGenerationValidator.ValidatedIdeationResult result = validator.validate(
                payload, 2, context, List.of(), List.of(), List.of()
        );

        assertThat(result.ideas()).hasSize(2);
        assertThat(result.ideas().getFirst().title()).isEqualTo("MySQL Outbox Concurrency Deep Dive");
        assertThat(result.ideas().getFirst().contentPillar()).isNull();
        assertThat(result.ideas().getFirst().relatedBrandBrainAttributes())
                .containsExactly("Backend Architecture", "Code-First Practical");
        assertThat(result.limitations()).containsExactly(IdeaGenerationValidator.DEFAULT_IDEATION_LIMITATION);
    }

    @Test
    void rejectsNullPayloadNullEmptyOrMismatchedCountsAndNullElements() {
        assertInvalid(null, 1, null, List.of(), List.of(), List.of());
        assertInvalid(new GeneratedIdeasPayload(null, List.of()), 1, null, List.of(), List.of(), List.of());
        assertInvalid(new GeneratedIdeasPayload(List.of(), List.of()), 1, null, List.of(), List.of(), List.of());
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("One", "Concept One", List.of())), List.of()),
                2, null, List.of(), List.of(), List.of()
        );
        assertInvalid(
                new GeneratedIdeasPayload(Arrays.asList(validCandidate("One", "Concept One", List.of()), null), List.of()),
                2, null, List.of(), List.of(), List.of()
        );
    }

    @Test
    void enforcesAllRequiredFieldsAndExactMaximumFieldBoundariesWithoutTruncation() {
        // Missing/blank required fields and confidence
        assertInvalidSingle(new GeneratedIdeaCandidate(
                " ", "Concept", "Desc", "Cat", null, "Audience", "Hook", "Format", "Fit", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", " ", "Desc", "Cat", null, "Audience", "Hook", "Format", "Fit", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", "Concept", " ", "Cat", null, "Audience", "Hook", "Format", "Fit", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", "Concept", "Desc", " ", null, "Audience", "Hook", "Format", "Fit", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", "Concept", "Desc", "Cat", null, " ", "Hook", "Format", "Fit", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", "Concept", "Desc", "Cat", null, "Audience", " ", "Format", "Fit", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", "Concept", "Desc", "Cat", null, "Audience", "Hook", " ", "Fit", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", "Concept", "Desc", "Cat", null, "Audience", "Hook", "Format", " ", List.of(), BrandBrainConfidence.HIGH));
        assertInvalidSingle(new GeneratedIdeaCandidate(
                "Title", "Concept", "Desc", "Cat", null, "Audience", "Hook", "Format", "Fit", List.of(), null));

        // Exact max boundaries pass
        BrandBrainContextDto fiveAttrContext = contextWith(
                List.of(
                        attr(BrandBrainAttributeType.PILLAR, "A1", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.PILLAR, "A2", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.PILLAR, "A3", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.PILLAR, "A4", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.PILLAR, "A5", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.PILLAR, "A6", BrandBrainReviewStatus.ACCEPTED)
                ),
                List.of()
        );
        GeneratedIdeaCandidate exactBoundary = new GeneratedIdeaCandidate(
                "t".repeat(200),
                "c".repeat(500),
                "d".repeat(1500),
                "g".repeat(100),
                "p".repeat(150),
                "a".repeat(300),
                "h".repeat(400),
                "f".repeat(100),
                "r".repeat(500),
                List.of("A1", "A2", "A3", "A4", "A5"),
                BrandBrainConfidence.MEDIUM
        );
        IdeaGenerationValidator.ValidatedIdeationResult exactResult = validator.validate(
                new GeneratedIdeasPayload(List.of(exactBoundary), List.of("l".repeat(500))),
                1, fiveAttrContext, List.of(), List.of(), List.of()
        );
        assertThat(exactResult.ideas().getFirst().title()).hasSize(200);

        // Exceeding any single max length or limitation length fails
        assertInvalidSingle(new GeneratedIdeaCandidate("t".repeat(201), "c", "d", "g", null, "a", "h", "f", "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c".repeat(501), "d", "g", null, "a", "h", "f", "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c", "d".repeat(1501), "g", null, "a", "h", "f", "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c", "d", "g".repeat(101), null, "a", "h", "f", "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c", "d", "g", "p".repeat(151), "a", "h", "f", "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c", "d", "g", null, "a".repeat(301), "h", "f", "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c", "d", "g", null, "a", "h".repeat(401), "f", "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c", "d", "g", null, "a", "h", "f".repeat(101), "r", List.of(), BrandBrainConfidence.LOW));
        assertInvalidSingle(new GeneratedIdeaCandidate("t", "c", "d", "g", null, "a", "h", "f", "r".repeat(501), List.of(), BrandBrainConfidence.LOW));
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid", "Valid Concept", List.of())), List.of("l".repeat(501))),
                1, null, List.of(), List.of(), List.of()
        );
    }

    @Test
    void rejectsWithinBatchVaultFreshVideoAndHistoricalVideoCollisionsWithoutBlockingDistinctIdeas() {
        // Duplicate titles within batch (case + whitespace difference)
        assertInvalid(
                new GeneratedIdeasPayload(List.of(
                        validCandidate("Spring Boot Caching", "Concept A", List.of()),
                        validCandidate("  spring   boot caching ", "Concept B", List.of())
                ), List.of()),
                2, null, List.of(), List.of(), List.of()
        );

        // Duplicate coreConcept within batch (case + whitespace difference)
        assertInvalid(
                new GeneratedIdeasPayload(List.of(
                        validCandidate("Title A", "Core   Concept Same", List.of()),
                        validCandidate("Title B", "core concept same", List.of())
                ), List.of()),
                2, null, List.of(), List.of(), List.of()
        );

        List<IdeaVaultItemDto> vault = List.of(
                new IdeaVaultItemDto(UUID.randomUUID(), "Spring Boot REST API Security Best Practices", null, "Backend", "IDEA", Instant.now(), Instant.now()),
                new IdeaVaultItemDto(UUID.randomUUID(), "Docker Multi-Stage Builds", null, "DevOps", "PLANNED", Instant.now(), Instant.now())
        );

        // Exact Idea Vault title match
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("  docker   multi-stage builds ", "New concept", List.of())), List.of()),
                1, null, List.of(), List.of(), vault
        );

        // Conservative high-overlap Idea Vault near-duplicate (same meaningful tokens reordered)
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Best Practices for Spring Boot REST API Security", "New concept", List.of())), List.of()),
                1, null, List.of(), List.of(), vault
        );

        // Distinct idea sharing a single technology word ("Spring") passes cleanly
        IdeaGenerationValidator.ValidatedIdeationResult distinctResult = validator.validate(
                new GeneratedIdeasPayload(List.of(validCandidate("Spring Modulith Event Boundaries Explained", "Modular monolith boundaries.", List.of())), List.of()),
                1, null, List.of(), List.of(), vault
        );
        assertThat(distinctResult.ideas()).hasSize(1);

        // Fresh published video collision
        List<YouTubeVideoAnalyticsItemDto> freshVideos = List.of(
                new YouTubeVideoAnalyticsItemDto("v1", "Kafka Dead Letter Topics", null, null, Instant.now(), 300L, "public", null)
        );
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("kafka   dead letter topics", "Concept", List.of())), List.of()),
                1, null, List.of(), freshVideos, List.of()
        );

        // Historical analyzed video collision
        List<AnalyzedVideoDto> historicalVideos = List.of(
                new AnalyzedVideoDto(UUID.randomUUID(), "h1", "Java Virtual Threads Walkthrough", Instant.now(), "a".repeat(64), Instant.now())
        );
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("JAVA VIRTUAL THREADS WALKTHROUGH", "Concept", List.of())), List.of()),
                1, null, historicalVideos, List.of(), List.of()
        );
    }

    @Test
    void rejectsRejectedThemeCollisionsInventedAttributesTooManyAttributesAndNullEntries() {
        BrandBrainContextDto context = contextWith(
                List.of(
                        attr(BrandBrainAttributeType.PILLAR, "Backend Architecture", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.RECURRING_THEME, "API Security", BrandBrainReviewStatus.EDITED),
                        attr(BrandBrainAttributeType.COVERED_TOPIC, "Spring Boot", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.CONTENT_FORMAT, "Tutorials", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.TONE_STYLE, "Pragmatic", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.AUDIENCE_HYPOTHESIS, "Junior Devs", BrandBrainReviewStatus.ACCEPTED)
                ),
                List.of(
                        attr(BrandBrainAttributeType.CONTENT_GAP, "Crypto Hype", BrandBrainReviewStatus.REJECTED)
                )
        );

        // Rejected theme collision in title, contentPillar, contentCategory, and relatedBrandBrainAttributes
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("  crypto   hype ", "Concept", List.of())), List.of()),
                1, context, List.of(), List.of(), List.of()
        );
        assertInvalid(
                new GeneratedIdeasPayload(List.of(new GeneratedIdeaCandidate(
                        "Valid Title", "Concept", "Desc", "crypto hype", null, "Audience", "Hook", "Format", "Fit", List.of(), BrandBrainConfidence.LOW
                )), List.of()),
                1, context, List.of(), List.of(), List.of()
        );
        assertInvalid(
                new GeneratedIdeasPayload(List.of(new GeneratedIdeaCandidate(
                        "Valid Title", "Concept", "Desc", "Backend", "Crypto   Hype", "Audience", "Hook", "Format", "Fit", List.of(), BrandBrainConfidence.LOW
                )), List.of()),
                1, context, List.of(), List.of(), List.of()
        );
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid Title", "Concept", List.of("Crypto Hype"))), List.of()),
                1, context, List.of(), List.of(), List.of()
        );

        // Invented attribute not in active attributes
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid Title", "Concept", List.of("Invented Attribute"))), List.of()),
                1, context, List.of(), List.of(), List.of()
        );

        // > 5 related attributes
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid Title", "Concept",
                        List.of("Backend Architecture", "API Security", "Spring Boot", "Tutorials", "Pragmatic", "Junior Devs"))), List.of()),
                1, context, List.of(), List.of(), List.of()
        );

        // Null/blank/duplicate inside relatedBrandBrainAttributes
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid Title", "Concept", Arrays.asList("Backend Architecture", null))), List.of()),
                1, context, List.of(), List.of(), List.of()
        );
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid Title", "Concept", List.of("Backend Architecture", "backend architecture"))), List.of()),
                1, context, List.of(), List.of(), List.of()
        );

        // No active Brand Brain attributes -> non-empty relatedBrandBrainAttributes rejected; empty/null allowed
        BrandBrainContextDto noActiveContext = contextWith(List.of(), List.of());
        assertInvalid(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid Title", "Concept", List.of("Anything"))), List.of()),
                1, noActiveContext, List.of(), List.of(), List.of()
        );
        assertThat(validator.validate(
                new GeneratedIdeasPayload(List.of(validCandidate("Valid Title", "Concept", null)), List.of()),
                1, noActiveContext, List.of(), List.of(), List.of()
        ).ideas().getFirst().relatedBrandBrainAttributes()).isEmpty();
    }

    @Test
    void resolvesSanitizedActiveLabelAliasesBackToCanonicalOriginalLabel() {
        BrandBrainContextDto context = contextWith(
                List.of(attr(BrandBrainAttributeType.PILLAR, "C++ <STL> Patterns", BrandBrainReviewStatus.ACCEPTED)),
                List.of(attr(BrandBrainAttributeType.CONTENT_GAP, "Legacy <XML> Hacks", BrandBrainReviewStatus.REJECTED))
        );

        IdeaGenerationValidator.ValidatedIdeationResult result = validator.validate(
                new GeneratedIdeasPayload(
                        List.of(validCandidate("Modern C++ Iterators", "Safe STL range idioms", List.of("C++ [STL] Patterns"))),
                        List.of("Metadata-based ideation")
                ),
                1,
                context,
                List.of(),
                List.of(),
                List.of()
        );

        assertThat(result.ideas().getFirst().relatedBrandBrainAttributes())
                .containsExactly("C++ <STL> Patterns");

        // Sanitized form of a rejected label is still rejected
        assertInvalid(
                new GeneratedIdeasPayload(
                        List.of(validCandidate("Legacy [XML] Hacks", "Concept", List.of())),
                        List.of()
                ),
                1,
                context,
                List.of(),
                List.of(),
                List.of()
        );
    }

    @Test
    void exactActiveLabelsTakePrecedenceOverSanitizedAliases() {
        BrandBrainContextDto context = contextWith(
                List.of(
                        attr(BrandBrainAttributeType.PILLAR, "C++ <STL> Patterns", BrandBrainReviewStatus.ACCEPTED),
                        attr(BrandBrainAttributeType.PILLAR, "C++ [STL] Patterns", BrandBrainReviewStatus.EDITED)
                ),
                List.of()
        );

        IdeaGenerationValidator.ValidatedIdeationResult result = validator.validate(
                new GeneratedIdeasPayload(
                        List.of(validCandidate("Exact Bracket Label Test", "Testing precedence", List.of("C++ [STL] Patterns"))),
                        List.of("Metadata-based ideation")
                ),
                1,
                context,
                List.of(),
                List.of(),
                List.of()
        );

        assertThat(result.ideas().getFirst().relatedBrandBrainAttributes())
                .containsExactly("C++ [STL] Patterns");
    }

    private void assertInvalidSingle(GeneratedIdeaCandidate candidate) {
        assertInvalid(new GeneratedIdeasPayload(List.of(candidate), List.of()), 1, null, List.of(), List.of(), List.of());
    }

    private void assertInvalid(
            GeneratedIdeasPayload payload,
            int requestedCount,
            BrandBrainContextDto context,
            List<AnalyzedVideoDto> historicalVideos,
            List<YouTubeVideoAnalyticsItemDto> freshVideos,
            List<IdeaVaultItemDto> vault
    ) {
        assertThatThrownBy(() -> validator.validate(payload, requestedCount, context, historicalVideos, freshVideos, vault))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to generate valid content ideas. Please try again later.");
    }

    private GeneratedIdeaCandidate validCandidate(String title, String coreConcept, List<String> relatedAttributes) {
        return new GeneratedIdeaCandidate(
                title,
                coreConcept,
                "Actionable breakdown steps.",
                "Software Engineering",
                null,
                "Backend developers",
                "Why your service fails under concurrent load",
                "Tutorial",
                "Fits creator engineering focus.",
                relatedAttributes,
                BrandBrainConfidence.HIGH
        );
    }

    private BrandBrainContextDto contextWith(
            List<BrandBrainAttributeDto> active,
            List<BrandBrainAttributeDto> excluded
    ) {
        return new BrandBrainContextDto(
                UUID.randomUUID(),
                null,
                true,
                UUID.randomUUID(),
                null,
                null,
                null,
                null,
                null,
                active,
                excluded,
                List.of()
        );
    }

    private BrandBrainAttributeDto attr(
            BrandBrainAttributeType type,
            String label,
            BrandBrainReviewStatus status
    ) {
        return new BrandBrainAttributeDto(
                UUID.randomUUID(),
                type,
                label,
                "Description",
                BrandBrainConfidence.HIGH,
                type == BrandBrainAttributeType.AUDIENCE_HYPOTHESIS,
                "Evidence",
                BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS,
                status,
                "a".repeat(64),
                Instant.now(),
                Instant.now()
        );
    }
}
