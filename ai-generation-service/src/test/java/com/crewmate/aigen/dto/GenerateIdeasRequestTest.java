package com.crewmate.aigen.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenerateIdeasRequestTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    void appliesDefaultsAndNormalizesOptionalFieldsSafely() {
        GenerateIdeasRequest defaulted = new GenerateIdeasRequest(
                null, "   ", "   ", "\t  ", null, null
        );

        assertThat(defaulted.ideaCount()).isEqualTo(5);
        assertThat(defaulted.language()).isEqualTo("English");
        assertThat(defaulted.instructions()).isNull();
        assertThat(defaulted.preferredFormat()).isNull();
        assertThat(defaulted.accountId()).isNull();
        assertThat(defaulted.includeUnlisted()).isFalse();
        assertThat(validator.validate(defaulted)).isEmpty();

        GenerateIdeasRequest trimmed = new GenerateIdeasRequest(
                1, "  Hindi  ", "  Focus on microservices  ", "  Short Video  ", UUID.randomUUID(), true
        );
        assertThat(trimmed.language()).isEqualTo("Hindi");
        assertThat(trimmed.instructions()).isEqualTo("Focus on microservices");
        assertThat(trimmed.preferredFormat()).isEqualTo("Short Video");
        assertThat(trimmed.includeUnlisted()).isTrue();
        assertThat(validator.validate(trimmed)).isEmpty();
    }

    @Test
    void validatesIdeaCountBoundariesStringLengthsAndIncludeUnlistedAccountRule() {
        assertThat(validator.validate(new GenerateIdeasRequest(1, null, null, null, null, false))).isEmpty();
        assertThat(validator.validate(new GenerateIdeasRequest(10, null, null, null, null, false))).isEmpty();

        assertHasViolation(new GenerateIdeasRequest(0, null, null, null, null, false), "ideaCount");
        assertHasViolation(new GenerateIdeasRequest(-1, null, null, null, null, false), "ideaCount");
        assertHasViolation(new GenerateIdeasRequest(11, null, null, null, null, false), "ideaCount");

        assertThat(validator.validate(new GenerateIdeasRequest(
                5, "x".repeat(50), "y".repeat(500), "z".repeat(100), null, false
        ))).isEmpty();

        assertHasViolation(new GenerateIdeasRequest(5, "x".repeat(51), null, null, null, false), "language");
        assertHasViolation(new GenerateIdeasRequest(5, null, "y".repeat(501), null, null, false), "instructions");
        assertHasViolation(new GenerateIdeasRequest(5, null, null, "z".repeat(101), null, false), "preferredFormat");

        // includeUnlisted=true without accountId must fail validation
        GenerateIdeasRequest ambiguousUnlisted = new GenerateIdeasRequest(5, null, null, null, null, true);
        assertThat(validator.validate(ambiguousUnlisted))
                .extracting(ConstraintViolation::getMessage)
                .contains("includeUnlisted requires accountId");
    }

    @Test
    void responseDtosFilterNullCollectionElementsAndRemainImmutable() {
        List<String> mutableAttrs = new ArrayList<>(Arrays.asList("Backend Engineering", null));
        GeneratedIdeaItem item = new GeneratedIdeaItem(
                "Title",
                "Core concept",
                "Detailed outline",
                "Engineering",
                "Backend",
                "Developers",
                "Opening hook",
                "Deep-Dive Video",
                "Matches pillar",
                mutableAttrs,
                BrandBrainConfidence.HIGH
        );
        mutableAttrs.add("Mutated Later");

        assertThat(item.relatedBrandBrainAttributes()).containsExactly("Backend Engineering");
        assertThatThrownBy(() -> item.relatedBrandBrainAttributes().add("Another"))
                .isInstanceOf(UnsupportedOperationException.class);

        GenerateIdeasResponse response = new GenerateIdeasResponse(
                1,
                "English",
                Arrays.asList(item, null),
                new IdeationContextSummary(true, 1, 0, 2, 3, false, false),
                Arrays.asList("No live YouTube metrics used", null)
        );
        assertThat(response.ideas()).containsExactly(item);
        assertThat(response.limitations()).containsExactly("No live YouTube metrics used");
        assertThatThrownBy(() -> response.ideas().add(item))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private void assertHasViolation(GenerateIdeasRequest request, String expectedProperty) {
        Set<ConstraintViolation<GenerateIdeasRequest>> violations = validator.validate(request);
        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .contains(expectedProperty);
    }
}
