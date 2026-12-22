package com.crewmate.userbrand.service;

import com.crewmate.userbrand.common.exception.BrandBrainConflictException;
import com.crewmate.userbrand.common.exception.InvalidBrandBrainRequestException;
import com.crewmate.userbrand.common.exception.ResourceNotFoundException;
import com.crewmate.userbrand.dto.BrandBrainAnalyzedVideoResponse;
import com.crewmate.userbrand.dto.BrandBrainAttributeResponse;
import com.crewmate.userbrand.dto.BrandBrainContextResponse;
import com.crewmate.userbrand.dto.BrandBrainContextResponse.CreatorProfileContext;
import com.crewmate.userbrand.dto.BrandBrainResponse;
import com.crewmate.userbrand.dto.CreateManualBrandBrainAttributeRequest;
import com.crewmate.userbrand.dto.ReviewBrandBrainAttributeRequest;
import com.crewmate.userbrand.dto.SaveBrandBrainSnapshotRequest;
import com.crewmate.userbrand.dto.SaveBrandBrainSnapshotRequest.SnapshotAnalyzedVideoItem;
import com.crewmate.userbrand.dto.SaveBrandBrainSnapshotRequest.SnapshotAttributeItem;
import com.crewmate.userbrand.entity.BrandBrain;
import com.crewmate.userbrand.entity.BrandBrainAnalyzedVideo;
import com.crewmate.userbrand.entity.BrandBrainAttribute;
import com.crewmate.userbrand.entity.BrandBrainAttributeType;
import com.crewmate.userbrand.entity.BrandBrainConfidence;
import com.crewmate.userbrand.entity.BrandBrainReviewStatus;
import com.crewmate.userbrand.entity.BrandBrainSource;
import com.crewmate.userbrand.entity.CreatorProfile;
import com.crewmate.userbrand.repository.BrandBrainAnalyzedVideoRepository;
import com.crewmate.userbrand.repository.BrandBrainAttributeRepository;
import com.crewmate.userbrand.repository.BrandBrainRepository;
import com.crewmate.userbrand.repository.CreatorProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Manages persistence, creator review lifecycle, deduplication, and effective context assembly
 * for creator Brand Brains.
 */
@Service
public class BrandBrainService {

    private static final String MANUAL_EVIDENCE_SUMMARY = "Added manually by creator";

    private final BrandBrainRepository brandBrainRepository;
    private final BrandBrainAttributeRepository attributeRepository;
    private final BrandBrainAnalyzedVideoRepository analyzedVideoRepository;
    private final CreatorProfileRepository creatorProfileRepository;

    public BrandBrainService(
            BrandBrainRepository brandBrainRepository,
            BrandBrainAttributeRepository attributeRepository,
            BrandBrainAnalyzedVideoRepository analyzedVideoRepository,
            CreatorProfileRepository creatorProfileRepository
    ) {
        this.brandBrainRepository = brandBrainRepository;
        this.attributeRepository = attributeRepository;
        this.analyzedVideoRepository = analyzedVideoRepository;
        this.creatorProfileRepository = creatorProfileRepository;
    }

    @Transactional(readOnly = true)
    public BrandBrainResponse getBrandBrain(UUID userId) {
        Optional<BrandBrain> existing = brandBrainRepository.findByUserId(userId);
        if (existing.isEmpty()) {
            return new BrandBrainResponse(
                    false,
                    null,
                    userId,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of()
            );
        }

        BrandBrain brandBrain = existing.get();
        List<BrandBrainAttribute> attributes = attributeRepository.findByBrandBrainIdOrderByCreatedAtAsc(brandBrain.getId());
        List<BrandBrainAnalyzedVideo> videos = analyzedVideoRepository.findByBrandBrainIdOrderByAnalyzedAtDesc(brandBrain.getId());
        return toBrandBrainResponse(brandBrain, attributes, videos);
    }

    @Transactional(readOnly = true)
    public BrandBrainContextResponse getEffectiveContext(UUID userId) {
        CreatorProfileContext profileContext = creatorProfileRepository.findByUserId(userId)
                .map(this::toCreatorProfileContext)
                .orElse(null);

        Optional<BrandBrain> existing = brandBrainRepository.findByUserId(userId);
        if (existing.isEmpty()) {
            return new BrandBrainContextResponse(
                    userId,
                    profileContext,
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of()
            );
        }

        BrandBrain brandBrain = existing.get();
        List<BrandBrainAttribute> attributes = attributeRepository.findByBrandBrainIdOrderByCreatedAtAsc(brandBrain.getId());
        List<BrandBrainAnalyzedVideo> videos = analyzedVideoRepository.findByBrandBrainIdOrderByAnalyzedAtDesc(brandBrain.getId());

        List<BrandBrainAttributeResponse> activeAttributes = attributes.stream()
                .filter(attr -> attr.getReviewStatus() == BrandBrainReviewStatus.ACCEPTED
                        || attr.getReviewStatus() == BrandBrainReviewStatus.EDITED)
                .map(this::toAttributeResponse)
                .toList();

        List<BrandBrainAttributeResponse> excludedAttributes = attributes.stream()
                .filter(attr -> attr.getReviewStatus() == BrandBrainReviewStatus.REJECTED)
                .map(this::toAttributeResponse)
                .toList();

        List<String> analyzedVideoIds = videos.stream()
                .map(BrandBrainAnalyzedVideo::getExternalVideoId)
                .toList();

        return new BrandBrainContextResponse(
                userId,
                profileContext,
                true,
                brandBrain.getId(),
                brandBrain.getLinkedSocialAccountId(),
                brandBrain.getChannelName(),
                brandBrain.getSourceFingerprint(),
                brandBrain.getAnalysisSummary(),
                brandBrain.getLastAnalyzedAt(),
                activeAttributes,
                excludedAttributes,
                analyzedVideoIds
        );
    }

    @Transactional
    public BrandBrainAttributeResponse reviewAttribute(
            UUID userId,
            UUID itemId,
            ReviewBrandBrainAttributeRequest request
    ) {
        BrandBrainAttribute attribute = attributeRepository.findByIdAndBrandBrainUserId(itemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand brain attribute not found"));

        switch (request.action()) {
            case ACCEPT -> attribute.setReviewStatus(BrandBrainReviewStatus.ACCEPTED);
            case REJECT -> attribute.setReviewStatus(BrandBrainReviewStatus.REJECTED);
            case EDIT -> applyCreatorEdit(attribute, request);
        }

        BrandBrainAttribute saved = attributeRepository.saveAndFlush(attribute);
        return toAttributeResponse(saved);
    }

    @Transactional
    public BrandBrainAttributeResponse createManualAttribute(
            UUID userId,
            CreateManualBrandBrainAttributeRequest request
    ) {
        String cleanedLabel = BrandBrainAttribute.cleanDisplayLabel(request.label());
        if (!StringUtils.hasText(cleanedLabel)) {
            throw new InvalidBrandBrainRequestException("label must not be blank");
        }
        String normalizedLabel = BrandBrainAttribute.normalizeLabel(cleanedLabel);

        BrandBrain brandBrain = brandBrainRepository.findByUserId(userId)
                .orElseGet(() -> createManualBaselineBrandBrain(userId));

        List<BrandBrainAttribute> existingAttributes =
                attributeRepository.findByBrandBrainIdOrderByCreatedAtAsc(brandBrain.getId());
        boolean duplicate = existingAttributes.stream()
                .anyMatch(attr -> attr.getAttributeType() == request.attributeType()
                        && attr.getNormalizedLabel().equals(normalizedLabel));
        if (duplicate) {
            throw new BrandBrainConflictException(
                    "A Brand Brain attribute with the same type and label already exists");
        }

        BrandBrainAttribute attribute = new BrandBrainAttribute();
        attribute.setBrandBrain(brandBrain);
        attribute.setAttributeType(request.attributeType());
        attribute.setLabel(cleanedLabel);
        attribute.setDescription(trimToNull(request.description()));
        attribute.setConfidence(BrandBrainConfidence.HIGH);
        attribute.setHypothesis(Boolean.TRUE.equals(request.hypothesis()));
        attribute.setEvidenceSummary(MANUAL_EVIDENCE_SUMMARY);
        attribute.setSource(BrandBrainSource.CREATOR_MANUAL_EDIT);
        attribute.setReviewStatus(BrandBrainReviewStatus.ACCEPTED);
        attribute.setSourceFingerprint(null);

        BrandBrainAttribute saved = attributeRepository.saveAndFlush(attribute);
        return toAttributeResponse(saved);
    }

    @Transactional
    public BrandBrainResponse saveAnalyzedSnapshot(UUID userId, SaveBrandBrainSnapshotRequest request) {
        if (userId == null) {
            throw new InvalidBrandBrainRequestException("userId is required");
        }

        String normalizedFingerprint = request.sourceFingerprint().trim().toLowerCase(Locale.ROOT);
        Map<AttributeKey, SnapshotAttributeItem> deduplicatedAttributes = validateAndDeduplicateAttributes(request.attributes());
        validateAnalyzedVideos(request.analyzedVideos());

        BrandBrain brandBrain = brandBrainRepository.findByUserId(userId)
                .orElseGet(() -> {
                    BrandBrain created = new BrandBrain();
                    created.setUserId(userId);
                    return created;
                });

        brandBrain.setLinkedSocialAccountId(request.linkedSocialAccountId());
        brandBrain.setChannelName(trimToNull(request.channelName()));
        brandBrain.setSourceFingerprint(normalizedFingerprint);
        brandBrain.setAnalysisSummary(request.analysisSummary().trim());
        brandBrain.setLastAnalyzedAt(request.lastAnalyzedAt());
        BrandBrain savedBrandBrain = brandBrainRepository.saveAndFlush(brandBrain);

        reconcileSnapshotAttributes(savedBrandBrain, normalizedFingerprint, deduplicatedAttributes);
        upsertAnalyzedVideos(savedBrandBrain, request.analyzedVideos(), request.lastAnalyzedAt());

        List<BrandBrainAttribute> allAttributes =
                attributeRepository.findByBrandBrainIdOrderByCreatedAtAsc(savedBrandBrain.getId());
        List<BrandBrainAnalyzedVideo> allVideos =
                analyzedVideoRepository.findByBrandBrainIdOrderByAnalyzedAtDesc(savedBrandBrain.getId());
        return toBrandBrainResponse(savedBrandBrain, allAttributes, allVideos);
    }

    private void applyCreatorEdit(BrandBrainAttribute attribute, ReviewBrandBrainAttributeRequest request) {
        String cleanedLabel = BrandBrainAttribute.cleanDisplayLabel(request.label());
        if (!StringUtils.hasText(cleanedLabel)) {
            throw new InvalidBrandBrainRequestException("label is required when action is EDIT");
        }
        String targetNormalizedLabel = BrandBrainAttribute.normalizeLabel(cleanedLabel);

        List<BrandBrainAttribute> siblingAttributes = attributeRepository.findByBrandBrainIdOrderByCreatedAtAsc(
                attribute.getBrandBrain().getId());
        boolean conflict = siblingAttributes.stream()
                .anyMatch(other -> !other.getId().equals(attribute.getId())
                        && other.getAttributeType() == attribute.getAttributeType()
                        && other.getNormalizedLabel().equals(targetNormalizedLabel));
        if (conflict) {
            throw new BrandBrainConflictException(
                    "Another Brand Brain attribute with the same type and label already exists");
        }

        attribute.setLabel(cleanedLabel);
        if (request.description() != null) {
            attribute.setDescription(trimToNull(request.description()));
        }
        if (request.hypothesis() != null) {
            attribute.setHypothesis(request.hypothesis());
        }
        attribute.setReviewStatus(BrandBrainReviewStatus.EDITED);
    }

    private BrandBrain createManualBaselineBrandBrain(UUID userId) {
        BrandBrain brandBrain = new BrandBrain();
        brandBrain.setUserId(userId);
        brandBrain.setSourceFingerprint(null);
        brandBrain.setAnalysisSummary(null);
        brandBrain.setLastAnalyzedAt(null);
        return brandBrainRepository.saveAndFlush(brandBrain);
    }

    private Map<AttributeKey, SnapshotAttributeItem> validateAndDeduplicateAttributes(
            List<SnapshotAttributeItem> rawAttributes
    ) {
        Map<AttributeKey, SnapshotAttributeItem> deduplicated = new LinkedHashMap<>();
        for (SnapshotAttributeItem item : rawAttributes) {
            if (item.source() != null && item.source() != BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS) {
                throw new InvalidBrandBrainRequestException(
                        "Internal AI snapshot attributes must use source YOUTUBE_CONTENT_ANALYSIS");
            }
            String cleanedLabel = BrandBrainAttribute.cleanDisplayLabel(item.label());
            if (!StringUtils.hasText(cleanedLabel)) {
                throw new InvalidBrandBrainRequestException("Attribute label must not be blank");
            }
            AttributeKey key = new AttributeKey(
                    item.attributeType(),
                    BrandBrainAttribute.normalizeLabel(cleanedLabel)
            );
            deduplicated.put(key, item);
        }
        return deduplicated;
    }

    private void validateAnalyzedVideos(List<SnapshotAnalyzedVideoItem> videos) {
        Set<String> seenVideoIds = new HashSet<>();
        for (SnapshotAnalyzedVideoItem video : videos) {
            String trimmedId = video.externalVideoId().trim();
            if (!seenVideoIds.add(trimmedId)) {
                throw new InvalidBrandBrainRequestException(
                        "Duplicate externalVideoId in analyzedVideos payload: " + trimmedId);
            }
        }
    }

    private void reconcileSnapshotAttributes(
            BrandBrain brandBrain,
            String normalizedFingerprint,
            Map<AttributeKey, SnapshotAttributeItem> incomingByKey
    ) {
        List<BrandBrainAttribute> existing =
                attributeRepository.findByBrandBrainIdOrderByCreatedAtAsc(brandBrain.getId());
        Map<AttributeKey, BrandBrainAttribute> existingByKey = new HashMap<>();
        for (BrandBrainAttribute attr : existing) {
            existingByKey.put(new AttributeKey(attr.getAttributeType(), attr.getNormalizedLabel()), attr);
        }

        List<BrandBrainAttribute> toSave = new ArrayList<>();
        for (Map.Entry<AttributeKey, SnapshotAttributeItem> entry : incomingByKey.entrySet()) {
            AttributeKey key = entry.getKey();
            SnapshotAttributeItem item = entry.getValue();
            BrandBrainAttribute existingAttr = existingByKey.get(key);

            if (existingAttr == null) {
                BrandBrainAttribute created = new BrandBrainAttribute();
                created.setBrandBrain(brandBrain);
                created.setAttributeType(item.attributeType());
                created.setLabel(item.label());
                created.setDescription(trimToNull(item.description()));
                created.setConfidence(item.confidence());
                created.setHypothesis(item.hypothesis());
                created.setEvidenceSummary(trimToNull(item.evidenceSummary()));
                created.setSource(BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS);
                created.setReviewStatus(BrandBrainReviewStatus.PENDING_REVIEW);
                created.setSourceFingerprint(normalizedFingerprint);
                toSave.add(created);
                continue;
            }

            if (existingAttr.getReviewStatus() == BrandBrainReviewStatus.ACCEPTED
                    || existingAttr.getReviewStatus() == BrandBrainReviewStatus.EDITED
                    || existingAttr.getReviewStatus() == BrandBrainReviewStatus.REJECTED) {
                // Creator-reviewed attributes (accepted, edited, or rejected) are preserved across AI refreshes.
                continue;
            }

            // Refresh evidence on unreviewed PENDING_REVIEW suggestions in place without creating duplicates.
            existingAttr.setDescription(trimToNull(item.description()));
            existingAttr.setConfidence(item.confidence());
            existingAttr.setHypothesis(item.hypothesis());
            existingAttr.setEvidenceSummary(trimToNull(item.evidenceSummary()));
            existingAttr.setSourceFingerprint(normalizedFingerprint);
            toSave.add(existingAttr);
        }

        if (!toSave.isEmpty()) {
            attributeRepository.saveAllAndFlush(toSave);
        }
    }

    private void upsertAnalyzedVideos(
            BrandBrain brandBrain,
            List<SnapshotAnalyzedVideoItem> incomingVideos,
            Instant defaultAnalyzedAt
    ) {
        if (incomingVideos.isEmpty()) {
            return;
        }

        List<BrandBrainAnalyzedVideo> existing =
                analyzedVideoRepository.findByBrandBrainIdOrderByAnalyzedAtDesc(brandBrain.getId());
        Map<String, BrandBrainAnalyzedVideo> existingByExternalId = new HashMap<>();
        for (BrandBrainAnalyzedVideo video : existing) {
            existingByExternalId.put(video.getExternalVideoId(), video);
        }

        List<BrandBrainAnalyzedVideo> toSave = new ArrayList<>();
        for (SnapshotAnalyzedVideoItem item : incomingVideos) {
            String trimmedExternalId = item.externalVideoId().trim();
            BrandBrainAnalyzedVideo entity = existingByExternalId.getOrDefault(trimmedExternalId, new BrandBrainAnalyzedVideo());
            entity.setBrandBrain(brandBrain);
            entity.setExternalVideoId(trimmedExternalId);
            entity.setVideoTitle(item.videoTitle().trim());
            entity.setPublishedAt(item.publishedAt());
            entity.setContentHash(item.contentHash().trim().toLowerCase(Locale.ROOT));
            entity.setAnalyzedAt(item.analyzedAt() != null ? item.analyzedAt() : defaultAnalyzedAt);
            toSave.add(entity);
        }

        analyzedVideoRepository.saveAllAndFlush(toSave);
    }

    private BrandBrainResponse toBrandBrainResponse(
            BrandBrain brandBrain,
            List<BrandBrainAttribute> attributes,
            List<BrandBrainAnalyzedVideo> videos
    ) {
        List<BrandBrainAttributeResponse> pending = new ArrayList<>();
        List<BrandBrainAttributeResponse> active = new ArrayList<>();
        List<BrandBrainAttributeResponse> rejected = new ArrayList<>();

        for (BrandBrainAttribute attribute : attributes) {
            BrandBrainAttributeResponse dto = toAttributeResponse(attribute);
            switch (attribute.getReviewStatus()) {
                case PENDING_REVIEW -> pending.add(dto);
                case ACCEPTED, EDITED -> active.add(dto);
                case REJECTED -> rejected.add(dto);
            }
        }

        List<BrandBrainAnalyzedVideoResponse> videoDtos = videos.stream()
                .map(this::toAnalyzedVideoResponse)
                .toList();

        return new BrandBrainResponse(
                true,
                brandBrain.getId(),
                brandBrain.getUserId(),
                brandBrain.getLinkedSocialAccountId(),
                brandBrain.getChannelName(),
                brandBrain.getSourceFingerprint(),
                brandBrain.getAnalysisSummary(),
                brandBrain.getLastAnalyzedAt(),
                brandBrain.getCreatedAt(),
                brandBrain.getUpdatedAt(),
                pending,
                active,
                rejected,
                videoDtos
        );
    }

    private BrandBrainAttributeResponse toAttributeResponse(BrandBrainAttribute attribute) {
        return new BrandBrainAttributeResponse(
                attribute.getId(),
                attribute.getAttributeType(),
                attribute.getLabel(),
                attribute.getDescription(),
                attribute.getConfidence(),
                attribute.isHypothesis(),
                attribute.getEvidenceSummary(),
                attribute.getSource(),
                attribute.getReviewStatus(),
                attribute.getSourceFingerprint(),
                attribute.getCreatedAt(),
                attribute.getUpdatedAt()
        );
    }

    private BrandBrainAnalyzedVideoResponse toAnalyzedVideoResponse(BrandBrainAnalyzedVideo video) {
        return new BrandBrainAnalyzedVideoResponse(
                video.getId(),
                video.getExternalVideoId(),
                video.getVideoTitle(),
                video.getPublishedAt(),
                video.getContentHash(),
                video.getAnalyzedAt()
        );
    }

    private CreatorProfileContext toCreatorProfileContext(CreatorProfile profile) {
        List<String> pillars = profile.getContentPillars() != null
                ? List.copyOf(profile.getContentPillars())
                : List.of();
        return new CreatorProfileContext(
                profile.getBio(),
                profile.getNiche(),
                profile.getLanguage(),
                profile.getTargetAudience(),
                pillars,
                profile.getBrandVoice(),
                profile.getBrandPreferences(),
                profile.getUpdatedAt()
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record AttributeKey(BrandBrainAttributeType attributeType, String normalizedLabel) {
    }
}
