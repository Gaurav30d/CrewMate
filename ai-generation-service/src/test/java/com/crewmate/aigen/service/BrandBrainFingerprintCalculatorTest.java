package com.crewmate.aigen.service;

import com.crewmate.aigen.dto.CreatorProfileContextDto;
import com.crewmate.aigen.dto.YouTubeMetricSummaryDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class BrandBrainFingerprintCalculatorTest {

    private static final Pattern LOWERCASE_SHA256 = Pattern.compile("^[a-f0-9]{64}$");
    private final BrandBrainFingerprintCalculator calculator = new BrandBrainFingerprintCalculator();

    @Test
    void sameInputsAlwaysProduceIdenticalLowercase64CharSha256Fingerprint() {
        CreatorProfileContextDto profile = sampleProfile("Software Engineering", Instant.parse("2026-12-10T10:00:00Z"));
        List<YouTubeVideoAnalyticsItemDto> videos = List.of(
                sampleVideo("vid-1", "Spring Boot Testing", "Unit tests", 320L, "public", "2026-12-01T10:00:00Z", 100L),
                sampleVideo("vid-2", "System Design", "Caching", 600L, "public", "2026-12-05T10:00:00Z", 500L)
        );

        String hash1 = calculator.computeChannelFingerprint(profile, 20, false, videos);
        String hash2 = calculator.computeChannelFingerprint(profile, 20, false, videos);

        assertThat(hash1).matches(LOWERCASE_SHA256);
        assertThat(hash1).isEqualTo(hash2);
        assertThat(calculator.computeVideoContentHash(videos.getFirst())).matches(LOWERCASE_SHA256);
    }

    @Test
    void changingAnalyticsMetricsDoesNotChangeFingerprintOrVideoHash() {
        CreatorProfileContextDto profile = sampleProfile("Software Engineering", Instant.parse("2026-12-10T10:00:00Z"));
        YouTubeVideoAnalyticsItemDto lowViews = sampleVideo(
                "vid-1", "Spring Boot Testing", "Unit tests", 320L, "public", "2026-12-01T10:00:00Z", 10L
        );
        YouTubeVideoAnalyticsItemDto viralViews = sampleVideo(
                "vid-1", "Spring Boot Testing", "Unit tests", 320L, "public", "2026-12-01T10:00:00Z", 999999L
        );

        assertThat(calculator.computeVideoContentHash(lowViews))
                .isEqualTo(calculator.computeVideoContentHash(viralViews));
        assertThat(calculator.computeChannelFingerprint(profile, 20, false, List.of(lowViews)))
                .isEqualTo(calculator.computeChannelFingerprint(profile, 20, false, List.of(viralViews)));
    }

    @Test
    void profileSelectionVideoMetadataAndOrderingChangesAlterFingerprint() {
        CreatorProfileContextDto profileA = sampleProfile("Software Engineering", Instant.parse("2026-12-10T10:00:00Z"));
        CreatorProfileContextDto profileB = sampleProfile("Tech & College Vlogs", Instant.parse("2026-12-10T10:00:00Z"));
        CreatorProfileContextDto profileUpdated = sampleProfile("Software Engineering", Instant.parse("2026-12-11T10:00:00Z"));

        YouTubeVideoAnalyticsItemDto v1 = sampleVideo(
                "vid-1", "Title One", "Desc 1", 120L, "public", "2026-12-01T10:00:00Z", 50L
        );
        YouTubeVideoAnalyticsItemDto v1Edited = sampleVideo(
                "vid-1", "Title One Updated", "Desc 1", 120L, "public", "2026-12-01T10:00:00Z", 50L
        );
        YouTubeVideoAnalyticsItemDto v2 = sampleVideo(
                "vid-2", "Title Two", "Desc 2", 240L, "public", "2026-12-02T10:00:00Z", 60L
        );

        String base = calculator.computeChannelFingerprint(profileA, 20, false, List.of(v1, v2));

        assertThat(calculator.computeChannelFingerprint(null, 20, false, List.of(v1, v2))).isNotEqualTo(base);
        assertThat(calculator.computeChannelFingerprint(profileB, 20, false, List.of(v1, v2))).isNotEqualTo(base);
        assertThat(calculator.computeChannelFingerprint(profileUpdated, 20, false, List.of(v1, v2))).isNotEqualTo(base);
        assertThat(calculator.computeChannelFingerprint(profileA, 10, false, List.of(v1, v2))).isNotEqualTo(base);
        assertThat(calculator.computeChannelFingerprint(profileA, 20, true, List.of(v1, v2))).isNotEqualTo(base);
        assertThat(calculator.computeChannelFingerprint(profileA, 20, false, List.of(v1Edited, v2))).isNotEqualTo(base);
        assertThat(calculator.computeChannelFingerprint(profileA, 20, false, List.of(v2, v1))).isNotEqualTo(base);
    }

    @Test
    void handlesMissingProfileAndNormalizesNullAndBlankValuesConsistently() {
        YouTubeVideoAnalyticsItemDto nullFields = new YouTubeVideoAnalyticsItemDto(
                "vid-x", "Video", null, null, null, null, null, null
        );
        YouTubeVideoAnalyticsItemDto blankFields = new YouTubeVideoAnalyticsItemDto(
                "  vid-x ", " Video ", "   ", null, null, null, "  ", null
        );

        assertThat(calculator.computeVideoContentHash(nullFields))
                .isEqualTo(calculator.computeVideoContentHash(blankFields))
                .matches(LOWERCASE_SHA256);

        String missingProfileHash = calculator.computeChannelFingerprint(null, 20, false, List.of(nullFields));
        assertThat(missingProfileHash).matches(LOWERCASE_SHA256);
        assertThat(calculator.computeChannelFingerprint(null, 20, false, List.of(blankFields)))
                .isEqualTo(missingProfileHash);

        // Collision-resistance check across field boundaries (["a", "b|c"] vs ["a|b", "c"])
        CreatorProfileContextDto pillarsSplit1 = new CreatorProfileContextDto(
                null, "Tech", "English", "Devs", List.of("a", "b|c"), "Clear", null, null
        );
        CreatorProfileContextDto pillarsSplit2 = new CreatorProfileContextDto(
                null, "Tech", "English", "Devs", List.of("a|b", "c"), "Clear", null, null
        );
        assertThat(calculator.computeChannelFingerprint(pillarsSplit1, 20, false, List.of()))
                .isNotEqualTo(calculator.computeChannelFingerprint(pillarsSplit2, 20, false, List.of()));
    }

    @Test
    void videoFieldMutationsPrivacyCaseUnicodeNullListAndAdjacentBoundariesBehaveDeterministically() {
        CreatorProfileContextDto profile = sampleProfile("Software Engineering", Instant.parse("2026-12-10T10:00:00Z"));
        YouTubeVideoAnalyticsItemDto baseVideo = sampleVideo(
                "vid-1", "Title", "Description A", 300L, "public", "2026-12-01T10:00:00Z", 10L
        );

        String baseHash = calculator.computeVideoContentHash(baseVideo);

        // Description, duration, privacy status, and publishedAt changes all alter the hash
        assertThat(calculator.computeVideoContentHash(sampleVideo(
                "vid-1", "Title", "Description B", 300L, "public", "2026-12-01T10:00:00Z", 10L
        ))).isNotEqualTo(baseHash);
        assertThat(calculator.computeVideoContentHash(sampleVideo(
                "vid-1", "Title", "Description A", 301L, "public", "2026-12-01T10:00:00Z", 10L
        ))).isNotEqualTo(baseHash);
        assertThat(calculator.computeVideoContentHash(sampleVideo(
                "vid-1", "Title", "Description A", 300L, "unlisted", "2026-12-01T10:00:00Z", 10L
        ))).isNotEqualTo(baseHash);
        assertThat(calculator.computeVideoContentHash(sampleVideo(
                "vid-1", "Title", "Description A", 300L, "public", "2026-12-02T10:00:00Z", 10L
        ))).isNotEqualTo(baseHash);

        // Privacy status case normalization produces identical hashes
        assertThat(calculator.computeVideoContentHash(sampleVideo(
                "vid-1", "Title", "Description A", 300L, "  PUBLIC ", "2026-12-01T10:00:00Z", 10L
        ))).isEqualTo(baseHash);

        // Adjacent scalar field boundary collision check
        String leftSplit = calculator.computeVideoContentHash(sampleVideo(
                "vid-1", "A", "BC", 300L, "public", "2026-12-01T10:00:00Z", 10L
        ));
        String rightSplit = calculator.computeVideoContentHash(sampleVideo(
                "vid-1", "AB", "C", 300L, "public", "2026-12-01T10:00:00Z", 10L
        ));
        assertThat(leftSplit).isNotEqualTo(rightSplit);

        // Null video list matches empty video list deterministically
        assertThat(calculator.computeChannelFingerprint(profile, 20, false, null))
                .isEqualTo(calculator.computeChannelFingerprint(profile, 20, false, List.of()))
                .matches(LOWERCASE_SHA256);

        // Unicode metadata hashes deterministically as lowercase 64-hex
        YouTubeVideoAnalyticsItemDto unicodeVideo = sampleVideo(
                "vid-u", "Java और सिस्टम डिज़ाइन 🚀", "हिंदी में पूरी जानकारी", 420L, "public", "2026-12-01T10:00:00Z", 0L
        );
        assertThat(calculator.computeVideoContentHash(unicodeVideo))
                .isEqualTo(calculator.computeVideoContentHash(unicodeVideo))
                .matches(LOWERCASE_SHA256);
    }

    private CreatorProfileContextDto sampleProfile(String niche, Instant updatedAt) {
        return new CreatorProfileContextDto(
                "Backend creator",
                niche,
                "English",
                "Backend engineers",
                List.of("Spring Boot", "System Design"),
                "Clear and practical",
                "Prefer concise code breakdowns",
                updatedAt
        );
    }

    private YouTubeVideoAnalyticsItemDto sampleVideo(
            String id,
            String title,
            String description,
            Long durationSeconds,
            String privacyStatus,
            String publishedAt,
            long views
    ) {
        return new YouTubeVideoAnalyticsItemDto(
                id,
                title,
                description,
                "https://img.example/" + id + ".jpg",
                Instant.parse(publishedAt),
                durationSeconds,
                privacyStatus,
                new YouTubeMetricSummaryDto(views, views * 2, 60, 10, 2, 1, 1, 0)
        );
    }
}
