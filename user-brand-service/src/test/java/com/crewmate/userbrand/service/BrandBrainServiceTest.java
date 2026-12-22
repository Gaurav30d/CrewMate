package com.crewmate.userbrand.service;

import com.crewmate.userbrand.common.exception.BrandBrainConflictException;
import com.crewmate.userbrand.common.exception.InvalidBrandBrainRequestException;
import com.crewmate.userbrand.common.exception.ResourceNotFoundException;
import com.crewmate.userbrand.dto.BrandBrainAttributeResponse;
import com.crewmate.userbrand.dto.BrandBrainContextResponse;
import com.crewmate.userbrand.dto.BrandBrainResponse;
import com.crewmate.userbrand.dto.CreateManualBrandBrainAttributeRequest;
import com.crewmate.userbrand.dto.ReviewBrandBrainAttributeRequest;
import com.crewmate.userbrand.dto.SaveBrandBrainSnapshotRequest;
import com.crewmate.userbrand.dto.SaveBrandBrainSnapshotRequest.SnapshotAnalyzedVideoItem;
import com.crewmate.userbrand.dto.SaveBrandBrainSnapshotRequest.SnapshotAttributeItem;
import com.crewmate.userbrand.entity.BrandBrainAttributeType;
import com.crewmate.userbrand.entity.BrandBrainConfidence;
import com.crewmate.userbrand.entity.BrandBrainReviewAction;
import com.crewmate.userbrand.entity.BrandBrainReviewStatus;
import com.crewmate.userbrand.entity.BrandBrainSource;
import com.crewmate.userbrand.entity.CreatorProfile;
import com.crewmate.userbrand.repository.BrandBrainAnalyzedVideoRepository;
import com.crewmate.userbrand.repository.BrandBrainAttributeRepository;
import com.crewmate.userbrand.repository.BrandBrainRepository;
import com.crewmate.userbrand.repository.CreatorProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@ActiveProfiles("test")
class BrandBrainServiceTest {

    private static final String FINGERPRINT_1 = "a".repeat(64);
    private static final String FINGERPRINT_2 = "b".repeat(64);
    private static final String VIDEO_HASH_1 = "1".repeat(64);
    private static final String VIDEO_HASH_2 = "2".repeat(64);

    @Autowired
    private BrandBrainService brandBrainService;

    @Autowired
    private BrandBrainRepository brandBrainRepository;

    @Autowired
    private BrandBrainAttributeRepository attributeRepository;

    @MockitoSpyBean
    private BrandBrainAnalyzedVideoRepository analyzedVideoRepository;

    @Autowired
    private CreatorProfileRepository creatorProfileRepository;

    @BeforeEach
    void setUp() {
        reset(analyzedVideoRepository);
        analyzedVideoRepository.deleteAll();
        attributeRepository.deleteAll();
        brandBrainRepository.deleteAll();
        creatorProfileRepository.deleteAll();
    }

    @Test
    void getBrandBrainAndContextReturnEmptyWhenNoRecordsExist() {
        UUID userId = UUID.randomUUID();

        BrandBrainResponse brandBrain = brandBrainService.getBrandBrain(userId);
        BrandBrainContextResponse context = brandBrainService.getEffectiveContext(userId);

        assertThat(brandBrain.exists()).isFalse();
        assertThat(brandBrain.id()).isNull();
        assertThat(brandBrain.userId()).isEqualTo(userId);
        assertThat(brandBrain.pendingAttributes()).isEmpty();
        assertThat(brandBrain.activeAttributes()).isEmpty();
        assertThat(brandBrain.rejectedAttributes()).isEmpty();
        assertThat(brandBrain.analyzedVideos()).isEmpty();

        assertThat(context.userId()).isEqualTo(userId);
        assertThat(context.creatorProfile()).isNull();
        assertThat(context.hasBrandBrain()).isFalse();
        assertThat(context.activeAttributes()).isEmpty();
        assertThat(context.excludedAttributes()).isEmpty();
        assertThat(context.analyzedVideoIds()).isEmpty();
    }

    @Test
    void saveSnapshotAndRefreshPreservesCreatorDecisionsAndUpdatesPendingInPlace() {
        UUID userId = UUID.randomUUID();
        UUID socialAccountId = UUID.randomUUID();
        Instant t1 = Instant.parse("2026-12-10T10:00:00Z");

        SaveBrandBrainSnapshotRequest initialSnapshot = new SaveBrandBrainSnapshotRequest(
                socialAccountId,
                "Creator Studio",
                FINGERPRINT_1,
                "Focuses on backend architecture tutorials and project walkthroughs.",
                t1,
                List.of(
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.PILLAR,
                                "  Backend   Architecture ",
                                "Initial AI description",
                                BrandBrainConfidence.MEDIUM,
                                false,
                                "Observed in 4 videos",
                                BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS
                        ),
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.TONE_STYLE,
                                "Pragmatic Step-by-Step",
                                "Direct instructional pacing",
                                BrandBrainConfidence.MEDIUM,
                                false,
                                "Observed in transcripts",
                                null
                        ),
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.AUDIENCE_HYPOTHESIS,
                                "Early-Career Developers",
                                "Assumed beginner to intermediate viewers",
                                BrandBrainConfidence.LOW,
                                true,
                                "Comment terminology",
                                null
                        ),
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.CONTENT_GAP,
                                "Deployment Walkthroughs",
                                "Rarely covers live deployment",
                                BrandBrainConfidence.LOW,
                                false,
                                "Missing from recent 5 videos",
                                null
                        ),
                        // Duplicate normalized key in the same snapshot payload should deduplicate cleanly
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.CONTENT_GAP,
                                "deployment walkthroughs",
                                "Updated within same payload",
                                BrandBrainConfidence.MEDIUM,
                                false,
                                "Updated within payload",
                                null
                        )
                ),
                List.of(
                        new SnapshotAnalyzedVideoItem("vid-1", "Video One", t1.minusSeconds(3600), VIDEO_HASH_1, t1)
                )
        );

        BrandBrainResponse saved = brandBrainService.saveAnalyzedSnapshot(userId, initialSnapshot);
        assertThat(saved.exists()).isTrue();
        assertThat(saved.pendingAttributes()).hasSize(4);
        assertThat(saved.activeAttributes()).isEmpty();
        assertThat(saved.rejectedAttributes()).isEmpty();
        assertThat(saved.analyzedVideos()).hasSize(1);

        UUID pillarId = findAttributeId(saved.pendingAttributes(), BrandBrainAttributeType.PILLAR, "Backend Architecture");
        UUID toneId = findAttributeId(saved.pendingAttributes(), BrandBrainAttributeType.TONE_STYLE, "Pragmatic Step-by-Step");
        UUID audienceId = findAttributeId(saved.pendingAttributes(), BrandBrainAttributeType.AUDIENCE_HYPOTHESIS, "Early-Career Developers");

        brandBrainService.reviewAttribute(userId, pillarId,
                new ReviewBrandBrainAttributeRequest(BrandBrainReviewAction.ACCEPT, null, null, null));
        brandBrainService.reviewAttribute(userId, toneId,
                new ReviewBrandBrainAttributeRequest(
                        BrandBrainReviewAction.EDIT,
                        "Pragmatic Step-by-Step",
                        "Creator-refined concise code-first tone",
                        false
                ));
        brandBrainService.reviewAttribute(userId, audienceId,
                new ReviewBrandBrainAttributeRequest(BrandBrainReviewAction.REJECT, null, null, null));

        Instant t2 = Instant.parse("2026-12-12T10:00:00Z");
        SaveBrandBrainSnapshotRequest refreshedSnapshot = new SaveBrandBrainSnapshotRequest(
                socialAccountId,
                "Creator Studio",
                FINGERPRINT_2,
                "Updated channel summary covering new videos.",
                t2,
                List.of(
                        // Case/whitespace variant of ACCEPTED attribute -> must NOT overwrite ACCEPTED description/confidence
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.PILLAR,
                                "backend architecture",
                                "Should not overwrite accepted description",
                                BrandBrainConfidence.LOW,
                                true,
                                "Different evidence",
                                null
                        ),
                        // Variant of EDITED attribute -> must NOT overwrite creator edit
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.TONE_STYLE,
                                "pragmatic   step-by-step",
                                "Should not overwrite creator edit",
                                BrandBrainConfidence.LOW,
                                true,
                                "Different evidence",
                                null
                        ),
                        // Variant of REJECTED attribute -> must NEVER resurrect as PENDING_REVIEW
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.AUDIENCE_HYPOTHESIS,
                                "early-career developers",
                                "Should remain rejected",
                                BrandBrainConfidence.HIGH,
                                false,
                                "More comments",
                                null
                        ),
                        // Variant of PENDING_REVIEW attribute -> SHOULD update in place cleanly
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.CONTENT_GAP,
                                "Deployment  Walkthroughs",
                                "Expanded deployment gap evidence across 10 uploads",
                                BrandBrainConfidence.HIGH,
                                false,
                                "Observed in 10 videos",
                                null
                        ),
                        // Newly discovered attribute -> inserts as PENDING_REVIEW
                        new SnapshotAttributeItem(
                                BrandBrainAttributeType.RECURRING_THEME,
                                "Debugging Production Issues",
                                "Strong focus on diagnostics",
                                BrandBrainConfidence.HIGH,
                                false,
                                "Observed in vid-2",
                                null
                        )
                ),
                List.of(
                        new SnapshotAnalyzedVideoItem("vid-1", "Video One Updated", t1.minusSeconds(3600), VIDEO_HASH_1, t2),
                        new SnapshotAnalyzedVideoItem("vid-2", "Video Two", t2.minusSeconds(1800), VIDEO_HASH_2, t2)
                )
        );

        BrandBrainResponse refreshed = brandBrainService.saveAnalyzedSnapshot(userId, refreshedSnapshot);

        assertThat(refreshed.sourceFingerprint()).isEqualTo(FINGERPRINT_2);
        assertThat(refreshed.analyzedVideos()).hasSize(2);
        assertThat(refreshed.activeAttributes()).hasSize(2);
        assertThat(refreshed.rejectedAttributes()).hasSize(1);
        assertThat(refreshed.pendingAttributes()).hasSize(2);

        BrandBrainAttributeResponse preservedAccepted = refreshed.activeAttributes().stream()
                .filter(attr -> attr.attributeType() == BrandBrainAttributeType.PILLAR)
                .findFirst().orElseThrow();
        assertThat(preservedAccepted.reviewStatus()).isEqualTo(BrandBrainReviewStatus.ACCEPTED);
        assertThat(preservedAccepted.description()).isEqualTo("Initial AI description");
        assertThat(preservedAccepted.confidence()).isEqualTo(BrandBrainConfidence.MEDIUM);

        BrandBrainAttributeResponse preservedEdited = refreshed.activeAttributes().stream()
                .filter(attr -> attr.attributeType() == BrandBrainAttributeType.TONE_STYLE)
                .findFirst().orElseThrow();
        assertThat(preservedEdited.reviewStatus()).isEqualTo(BrandBrainReviewStatus.EDITED);
        assertThat(preservedEdited.description()).isEqualTo("Creator-refined concise code-first tone");

        BrandBrainAttributeResponse stillRejected = refreshed.rejectedAttributes().getFirst();
        assertThat(stillRejected.reviewStatus()).isEqualTo(BrandBrainReviewStatus.REJECTED);
        assertThat(stillRejected.label()).isEqualTo("Early-Career Developers");

        BrandBrainAttributeResponse updatedPending = refreshed.pendingAttributes().stream()
                .filter(attr -> attr.attributeType() == BrandBrainAttributeType.CONTENT_GAP)
                .findFirst().orElseThrow();
        assertThat(updatedPending.description()).isEqualTo("Expanded deployment gap evidence across 10 uploads");
        assertThat(updatedPending.confidence()).isEqualTo(BrandBrainConfidence.HIGH);
        assertThat(updatedPending.sourceFingerprint()).isEqualTo(FINGERPRINT_2);
    }

    @Test
    void manualCreationEditCollisionAndUserIsolationWorkAsExpected() {
        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        BrandBrainAttributeResponse manual = brandBrainService.createManualAttribute(
                ownerId,
                new CreateManualBrandBrainAttributeRequest(
                        BrandBrainAttributeType.CONTENT_FORMAT,
                        "Deep-Dive Breakdowns",
                        "Long-form technical explainers",
                        false
                )
        );
        assertThat(manual.source()).isEqualTo(BrandBrainSource.CREATOR_MANUAL_EDIT);
        assertThat(manual.reviewStatus()).isEqualTo(BrandBrainReviewStatus.ACCEPTED);
        assertThat(manual.confidence()).isEqualTo(BrandBrainConfidence.HIGH);
        assertThat(manual.hypothesis()).isFalse();

        // Normalized duplicate of same type should throw conflict
        assertThatThrownBy(() -> brandBrainService.createManualAttribute(
                ownerId,
                new CreateManualBrandBrainAttributeRequest(
                        BrandBrainAttributeType.CONTENT_FORMAT,
                        "  deep-dive   breakdowns ",
                        "Duplicate",
                        false
                )
        )).isInstanceOf(BrandBrainConflictException.class);

        // Same label under a different attributeType is permitted
        BrandBrainAttributeResponse secondItem = brandBrainService.createManualAttribute(
                ownerId,
                new CreateManualBrandBrainAttributeRequest(
                        BrandBrainAttributeType.PILLAR,
                        "Deep-Dive Breakdowns",
                        "Used as pillar",
                        false
                )
        );

        // Renaming second item to another existing attribute in same type conflicts; blank label is rejected
        brandBrainService.createManualAttribute(
                ownerId,
                new CreateManualBrandBrainAttributeRequest(
                        BrandBrainAttributeType.PILLAR,
                        "System Design",
                        null,
                        false
                )
        );
        assertThatThrownBy(() -> brandBrainService.reviewAttribute(
                ownerId,
                secondItem.id(),
                new ReviewBrandBrainAttributeRequest(BrandBrainReviewAction.EDIT, "  system   design ", null, null)
        )).isInstanceOf(BrandBrainConflictException.class);

        assertThatThrownBy(() -> brandBrainService.reviewAttribute(
                ownerId,
                secondItem.id(),
                new ReviewBrandBrainAttributeRequest(BrandBrainReviewAction.EDIT, "   ", null, null)
        )).isInstanceOf(InvalidBrandBrainRequestException.class);

        // Another user cannot review owner's item
        assertThatThrownBy(() -> brandBrainService.reviewAttribute(
                otherUserId,
                manual.id(),
                new ReviewBrandBrainAttributeRequest(BrandBrainReviewAction.REJECT, null, null, null)
        )).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void effectiveContextMergesCreatorProfileAndApprovedAttributesOnly() {
        UUID userId = UUID.randomUUID();

        CreatorProfile profile = new CreatorProfile();
        profile.setUserId(userId);
        profile.setBio("Educator building developer content");
        profile.setNiche("Software Engineering");
        profile.setLanguage("English");
        profile.setTargetAudience("Backend Engineers");
        profile.setContentPillars(List.of("APIs", "Databases"));
        profile.setBrandVoice("Clear and practical");
        profile.setBrandPreferences("Avoid clickbait");
        creatorProfileRepository.saveAndFlush(profile);

        brandBrainService.saveAnalyzedSnapshot(userId, new SaveBrandBrainSnapshotRequest(
                UUID.randomUUID(),
                "Engineering Channel",
                FINGERPRINT_1,
                "Consistent backend focus",
                Instant.parse("2026-12-12T10:00:00Z"),
                List.of(
                        new SnapshotAttributeItem(BrandBrainAttributeType.COVERED_TOPIC, "Spring Security",
                                null, BrandBrainConfidence.HIGH, false, null, null),
                        new SnapshotAttributeItem(BrandBrainAttributeType.COVERED_TOPIC, "Unreviewed Suggestion",
                                null, BrandBrainConfidence.LOW, false, null, null),
                        new SnapshotAttributeItem(BrandBrainAttributeType.COVERED_TOPIC, "Rejected Noise",
                                null, BrandBrainConfidence.LOW, true, null, null)
                ),
                List.of(new SnapshotAnalyzedVideoItem("vid-abc", "Spring Security", null, VIDEO_HASH_1, null))
        ));

        BrandBrainResponse loaded = brandBrainService.getBrandBrain(userId);
        brandBrainService.reviewAttribute(userId,
                findAttributeId(loaded.pendingAttributes(), BrandBrainAttributeType.COVERED_TOPIC, "Spring Security"),
                new ReviewBrandBrainAttributeRequest(BrandBrainReviewAction.ACCEPT, null, null, null));
        brandBrainService.reviewAttribute(userId,
                findAttributeId(loaded.pendingAttributes(), BrandBrainAttributeType.COVERED_TOPIC, "Rejected Noise"),
                new ReviewBrandBrainAttributeRequest(BrandBrainReviewAction.REJECT, null, null, null));

        BrandBrainContextResponse context = brandBrainService.getEffectiveContext(userId);
        assertThat(context.creatorProfile()).isNotNull();
        assertThat(context.creatorProfile().niche()).isEqualTo("Software Engineering");
        assertThat(context.hasBrandBrain()).isTrue();
        assertThat(context.activeAttributes())
                .extracting(BrandBrainAttributeResponse::label)
                .containsExactly("Spring Security");
        assertThat(context.excludedAttributes())
                .extracting(BrandBrainAttributeResponse::label)
                .containsExactly("Rejected Noise");
        assertThat(context.analyzedVideoIds()).containsExactly("vid-abc");
    }

    @Test
    void snapshotValidationRejectsManualSourceClaimAndDuplicateVideos() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-12T10:00:00Z");

        SaveBrandBrainSnapshotRequest spoofedSource = new SaveBrandBrainSnapshotRequest(
                null,
                "Channel",
                FINGERPRINT_1,
                "Summary",
                now,
                List.of(new SnapshotAttributeItem(
                        BrandBrainAttributeType.PILLAR,
                        "Spoofed Manual",
                        null,
                        BrandBrainConfidence.HIGH,
                        false,
                        null,
                        BrandBrainSource.CREATOR_MANUAL_EDIT
                )),
                List.of()
        );
        assertThatThrownBy(() -> brandBrainService.saveAnalyzedSnapshot(userId, spoofedSource))
                .isInstanceOf(InvalidBrandBrainRequestException.class);

        SaveBrandBrainSnapshotRequest duplicateVideos = new SaveBrandBrainSnapshotRequest(
                null,
                "Channel",
                FINGERPRINT_1,
                "Summary",
                now,
                List.of(),
                List.of(
                        new SnapshotAnalyzedVideoItem("dup-id", "First", null, VIDEO_HASH_1, null),
                        new SnapshotAnalyzedVideoItem("dup-id", "Second", null, VIDEO_HASH_2, null)
                )
        );
        assertThatThrownBy(() -> brandBrainService.saveAnalyzedSnapshot(userId, duplicateVideos))
                .isInstanceOf(InvalidBrandBrainRequestException.class);
    }

    @Test
    void snapshotPersistenceRollsBackCompletelyOnMidTransactionFailure() {
        UUID userId = UUID.randomUUID();
        doThrow(new DataIntegrityViolationException("Simulated video persistence failure"))
                .when(analyzedVideoRepository).saveAllAndFlush(anyList());

        SaveBrandBrainSnapshotRequest request = new SaveBrandBrainSnapshotRequest(
                UUID.randomUUID(),
                "Rollback Channel",
                FINGERPRINT_1,
                "Summary before failure",
                Instant.parse("2026-12-12T10:00:00Z"),
                List.of(new SnapshotAttributeItem(
                        BrandBrainAttributeType.PILLAR,
                        "Should Roll Back",
                        "Attribute description",
                        BrandBrainConfidence.HIGH,
                        false,
                        null,
                        BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS
                )),
                List.of(new SnapshotAnalyzedVideoItem("vid-rollback", "Video", null, VIDEO_HASH_1, null))
        );

        assertThatThrownBy(() -> brandBrainService.saveAnalyzedSnapshot(userId, request))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(brandBrainRepository.findByUserId(userId)).isEmpty();
        assertThat(attributeRepository.findAll()).isEmpty();
        assertThat(analyzedVideoRepository.findAll()).isEmpty();
    }

    @Test
    void manualCreationLeavesAnalysisMetadataNullAndPreservesManualAttributesOnFirstSnapshot() {
        UUID userId = UUID.randomUUID();

        brandBrainService.createManualAttribute(
                userId,
                new CreateManualBrandBrainAttributeRequest(
                        BrandBrainAttributeType.PILLAR,
                        "Backend Reliability",
                        "Creator-defined core pillar",
                        false
                )
        );

        BrandBrainResponse manualOnly = brandBrainService.getBrandBrain(userId);
        assertThat(manualOnly.exists()).isTrue();
        assertThat(manualOnly.sourceFingerprint()).isNull();
        assertThat(manualOnly.analysisSummary()).isNull();
        assertThat(manualOnly.lastAnalyzedAt()).isNull();
        assertThat(manualOnly.activeAttributes()).hasSize(1);

        BrandBrainContextResponse manualOnlyContext = brandBrainService.getEffectiveContext(userId);
        assertThat(manualOnlyContext.hasBrandBrain()).isTrue();
        assertThat(manualOnlyContext.sourceFingerprint()).isNull();
        assertThat(manualOnlyContext.analysisSummary()).isNull();
        assertThat(manualOnlyContext.lastAnalyzedAt()).isNull();
        assertThat(manualOnlyContext.activeAttributes())
                .extracting(BrandBrainAttributeResponse::label)
                .containsExactly("Backend Reliability");

        Instant analyzedAt = Instant.parse("2026-12-14T09:30:00Z");
        BrandBrainResponse analyzed = brandBrainService.saveAnalyzedSnapshot(
                userId,
                new SaveBrandBrainSnapshotRequest(
                        UUID.randomUUID(),
                        "Verified Engineering",
                        FINGERPRINT_1,
                        "Deep-dive engineering tutorials.",
                        analyzedAt,
                        List.of(new SnapshotAttributeItem(
                                BrandBrainAttributeType.RECURRING_THEME,
                                "Spring Boot Testing",
                                "Observed in recent uploads",
                                BrandBrainConfidence.HIGH,
                                false,
                                "Video transcripts",
                                BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS
                        )),
                        List.of(new SnapshotAnalyzedVideoItem("vid-100", "Testing Tips", analyzedAt, VIDEO_HASH_1, analyzedAt))
                )
        );

        assertThat(analyzed.sourceFingerprint()).isEqualTo(FINGERPRINT_1);
        assertThat(analyzed.analysisSummary()).isEqualTo("Deep-dive engineering tutorials.");
        assertThat(analyzed.lastAnalyzedAt()).isEqualTo(analyzedAt);
        assertThat(analyzed.activeAttributes())
                .extracting(BrandBrainAttributeResponse::label)
                .containsExactly("Backend Reliability");
        assertThat(analyzed.activeAttributes().getFirst().source()).isEqualTo(BrandBrainSource.CREATOR_MANUAL_EDIT);
        assertThat(analyzed.pendingAttributes())
                .extracting(BrandBrainAttributeResponse::label)
                .containsExactly("Spring Boot Testing");
    }

    private UUID findAttributeId(
            List<BrandBrainAttributeResponse> items,
            BrandBrainAttributeType type,
            String label
    ) {
        return items.stream()
                .filter(item -> item.attributeType() == type && item.label().equals(label))
                .findFirst()
                .orElseThrow()
                .id();
    }
}
