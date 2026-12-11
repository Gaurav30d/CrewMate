package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.CreateLibraryItemRequest;
import com.crewmate.content.dto.LibraryItemResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.RepurposedLibraryItemResponse;
import com.crewmate.content.dto.RepurposedScriptSectionDto;
import com.crewmate.content.dto.SaveRepurposedDraftRequest;
import com.crewmate.content.dto.SaveRepurposedDraftsBatchRequest;
import com.crewmate.content.dto.SaveRepurposedDraftsBatchResponse;
import com.crewmate.content.dto.UpdateLibraryItemRequest;
import com.crewmate.content.dto.UpdateRepurposedDraftRequest;
import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.entity.RepurposedPlatform;
import com.crewmate.content.repository.ContentLibraryRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Handles Content Library CRUD and repurposed draft persistence scoped strictly to the authenticated creator.
 */
@Service
public class ContentLibraryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_CONTENT_LENGTH = 10000;
    private static final List<ContentType> STANDARD_LIBRARY_TYPES = List.of(ContentType.HOOK, ContentType.SCRIPT);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<RepurposedScriptSectionDto>> SECTIONS_TYPE_REF = new TypeReference<>() {};
    private static final TypeReference<List<String>> HASHTAGS_TYPE_REF = new TypeReference<>() {};

    private final ContentLibraryRepository contentLibraryRepository;

    public ContentLibraryService(ContentLibraryRepository contentLibraryRepository) {
        this.contentLibraryRepository = contentLibraryRepository;
    }

    @Transactional
    public LibraryItemResponse saveItem(UUID userId, CreateLibraryItemRequest request) {
        if (request.contentType() == ContentType.REPURPOSED) {
            throw new IllegalArgumentException("Repurposed drafts must be saved via /api/library/repurposed");
        }
        ContentLibraryItem item = new ContentLibraryItem();
        item.setUserId(userId);
        item.setTitle(request.title());
        item.setContentType(request.contentType());
        item.setContent(request.content());

        ContentLibraryItem saved = contentLibraryRepository.saveAndFlush(item);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<LibraryItemResponse> listItems(UUID userId, ContentType contentType, int page, int size) {
        Pageable pageable = buildDescendingPageable(page, size);

        Page<ContentLibraryItem> itemPage = contentType != null
                ? contentLibraryRepository.findAllByUserIdAndContentType(userId, contentType, pageable)
                : contentLibraryRepository.findAllByUserIdAndContentTypeIn(userId, STANDARD_LIBRARY_TYPES, pageable);

        return new PagedResponse<>(
                itemPage.getContent().stream().map(this::toResponse).toList(),
                itemPage.getNumber(),
                itemPage.getSize(),
                itemPage.getTotalElements(),
                itemPage.getTotalPages(),
                itemPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public LibraryItemResponse getItem(UUID userId, UUID itemId) {
        ContentLibraryItem item = findOwnedItem(userId, itemId);
        return toResponse(item);
    }

    @Transactional
    public LibraryItemResponse updateItem(UUID userId, UUID itemId, UpdateLibraryItemRequest request) {
        ContentLibraryItem item = findOwnedItem(userId, itemId);
        if (item.getContentType() == ContentType.REPURPOSED) {
            throw new IllegalArgumentException("Repurposed drafts must be updated via /api/library/repurposed/{id}");
        }
        if (request.title() != null) {
            item.setTitle(request.title());
        }
        if (request.content() != null) {
            item.setContent(request.content());
        }

        ContentLibraryItem updated = contentLibraryRepository.saveAndFlush(item);
        return toResponse(updated);
    }

    @Transactional
    public void deleteItem(UUID userId, UUID itemId) {
        ContentLibraryItem item = findOwnedItem(userId, itemId);
        contentLibraryRepository.delete(item);
    }

    @Transactional
    public RepurposedLibraryItemResponse saveRepurposedDraft(UUID userId, SaveRepurposedDraftRequest request) {
        validateSourceOwnership(userId, request.sourceLibraryItemId());
        ContentLibraryItem saved = persistRepurposedDraft(userId, request);
        return toRepurposedResponse(saved);
    }

    @Transactional
    public SaveRepurposedDraftsBatchResponse saveRepurposedDraftsBatch(
            UUID userId,
            SaveRepurposedDraftsBatchRequest request
    ) {
        Set<UUID> verifiedSourceIds = new HashSet<>();
        List<RepurposedLibraryItemResponse> savedItems = new ArrayList<>(request.drafts().size());
        for (SaveRepurposedDraftRequest draft : request.drafts()) {
            UUID sourceId = draft.sourceLibraryItemId();
            if (sourceId != null && verifiedSourceIds.add(sourceId)) {
                validateSourceOwnership(userId, sourceId);
            }
            ContentLibraryItem saved = persistRepurposedDraft(userId, draft);
            savedItems.add(toRepurposedResponse(saved));
        }
        return new SaveRepurposedDraftsBatchResponse(List.copyOf(savedItems));
    }

    @Transactional(readOnly = true)
    public PagedResponse<RepurposedLibraryItemResponse> listRepurposedDrafts(
            UUID userId,
            RepurposedPlatform platform,
            UUID sourceLibraryItemId,
            int page,
            int size
    ) {
        Pageable pageable = buildDescendingPageable(page, size);
        Page<ContentLibraryItem> itemPage = contentLibraryRepository.findAll(
                buildRepurposedFilterSpec(userId, platform, sourceLibraryItemId),
                pageable
        );
        return new PagedResponse<>(
                itemPage.getContent().stream().map(this::toRepurposedResponse).toList(),
                itemPage.getNumber(),
                itemPage.getSize(),
                itemPage.getTotalElements(),
                itemPage.getTotalPages(),
                itemPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public RepurposedLibraryItemResponse getRepurposedDraft(UUID userId, UUID itemId) {
        ContentLibraryItem item = findOwnedRepurposedItem(userId, itemId);
        return toRepurposedResponse(item);
    }

    @Transactional
    public RepurposedLibraryItemResponse updateRepurposedDraft(
            UUID userId,
            UUID itemId,
            UpdateRepurposedDraftRequest request
    ) {
        ContentLibraryItem item = findOwnedRepurposedItem(userId, itemId);
        RepurposedPlatform platform = item.getPlatform();
        if (platform == null) {
            throw new IllegalStateException("Repurposed draft is missing platform metadata");
        }

        applyRepurposedFields(
                item,
                platform,
                request.title(),
                request.hook(),
                request.sections(),
                request.body(),
                request.caption(),
                request.callToAction(),
                request.hashtags(),
                request.estimatedDurationSeconds()
        );

        ContentLibraryItem updated = contentLibraryRepository.saveAndFlush(item);
        return toRepurposedResponse(updated);
    }

    @Transactional
    public void deleteRepurposedDraft(UUID userId, UUID itemId) {
        ContentLibraryItem item = findOwnedRepurposedItem(userId, itemId);
        contentLibraryRepository.delete(item);
    }

    private ContentLibraryItem persistRepurposedDraft(UUID userId, SaveRepurposedDraftRequest request) {
        ContentLibraryItem item = new ContentLibraryItem();
        item.setUserId(userId);
        item.setContentType(ContentType.REPURPOSED);
        item.setPlatform(request.platform());
        item.setSourceLibraryItemId(request.sourceLibraryItemId());
        item.setSourceType(request.sourceType());

        applyRepurposedFields(
                item,
                request.platform(),
                request.title(),
                request.hook(),
                request.sections(),
                request.body(),
                request.caption(),
                request.callToAction(),
                request.hashtags(),
                request.estimatedDurationSeconds()
        );

        return contentLibraryRepository.saveAndFlush(item);
    }

    private void applyRepurposedFields(
            ContentLibraryItem item,
            RepurposedPlatform platform,
            String title,
            String hook,
            List<RepurposedScriptSectionDto> sections,
            String body,
            String caption,
            String callToAction,
            List<String> hashtags,
            Integer estimatedDurationSeconds
    ) {
        validatePlatformSpecificFields(platform, sections, body, estimatedDurationSeconds);

        List<RepurposedScriptSectionDto> normalizedSections = isVideoPlatform(platform)
                ? List.copyOf(sections)
                : List.of();
        String normalizedBody = isVideoPlatform(platform) ? null : body;
        String normalizedCaption = isVideoPlatform(platform) ? caption : null;
        Integer normalizedDuration = isVideoPlatform(platform) ? estimatedDurationSeconds : null;
        List<String> normalizedHashtags = hashtags != null ? List.copyOf(hashtags) : List.of();

        item.setTitle(title);
        item.setHook(hook);
        item.setSectionsJson(isVideoPlatform(platform) ? writeJson(normalizedSections) : null);
        item.setBody(normalizedBody);
        item.setCaption(normalizedCaption);
        item.setCallToAction(callToAction);
        item.setHashtagsJson(writeJson(normalizedHashtags));
        item.setEstimatedDurationSeconds(normalizedDuration);
        item.setContent(buildReadableContent(
                platform,
                hook,
                normalizedSections,
                normalizedBody,
                normalizedCaption,
                callToAction,
                normalizedHashtags
        ));
    }

    private void validatePlatformSpecificFields(
            RepurposedPlatform platform,
            List<RepurposedScriptSectionDto> sections,
            String body,
            Integer estimatedDurationSeconds
    ) {
        if (isVideoPlatform(platform)) {
            if (sections == null || sections.isEmpty()) {
                throw new IllegalArgumentException(
                        "Video platforms require at least one script section"
                );
            }
            if (estimatedDurationSeconds == null || estimatedDurationSeconds <= 0) {
                throw new IllegalArgumentException(
                        "Video platforms require a positive estimatedDurationSeconds"
                );
            }
        } else if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Written platforms require a non-blank body");
        }
    }

    private void validateSourceOwnership(UUID userId, UUID sourceLibraryItemId) {
        if (sourceLibraryItemId != null
                && contentLibraryRepository.findByIdAndUserId(sourceLibraryItemId, userId).isEmpty()) {
            throw new ResourceNotFoundException("Referenced source content item not found");
        }
    }

    private ContentLibraryItem findOwnedItem(UUID userId, UUID itemId) {
        return contentLibraryRepository.findByIdAndUserId(itemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Content item not found"));
    }

    private ContentLibraryItem findOwnedRepurposedItem(UUID userId, UUID itemId) {
        return contentLibraryRepository.findByIdAndUserIdAndContentType(itemId, userId, ContentType.REPURPOSED)
                .orElseThrow(() -> new ResourceNotFoundException("Repurposed draft not found"));
    }

    private Pageable buildDescendingPageable(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    private Specification<ContentLibraryItem> buildRepurposedFilterSpec(
            UUID userId,
            RepurposedPlatform platform,
            UUID sourceLibraryItemId
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("userId"), userId));
            predicates.add(cb.equal(root.get("contentType"), ContentType.REPURPOSED));
            if (platform != null) {
                predicates.add(cb.equal(root.get("platform"), platform));
            }
            if (sourceLibraryItemId != null) {
                predicates.add(cb.equal(root.get("sourceLibraryItemId"), sourceLibraryItemId));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private boolean isVideoPlatform(RepurposedPlatform platform) {
        return platform == RepurposedPlatform.INSTAGRAM_REEL || platform == RepurposedPlatform.YOUTUBE_SHORT;
    }

    private String buildReadableContent(
            RepurposedPlatform platform,
            String hook,
            List<RepurposedScriptSectionDto> sections,
            String body,
            String caption,
            String callToAction,
            List<String> hashtags
    ) {
        List<String> parts = new ArrayList<>();
        parts.add(hook);

        if (isVideoPlatform(platform)) {
            for (RepurposedScriptSectionDto section : sections) {
                StringBuilder sectionBlock = new StringBuilder();
                sectionBlock.append("[").append(section.label()).append("]\n").append(section.spokenText());
                if (section.visualSuggestion() != null) {
                    sectionBlock.append("\nVisual: ").append(section.visualSuggestion());
                }
                parts.add(sectionBlock.toString());
            }
            if (caption != null) {
                parts.add(caption);
            }
        } else {
            parts.add(body);
        }

        parts.add(callToAction);
        if (!hashtags.isEmpty()) {
            parts.add(String.join(" ", hashtags));
        }

        String joined = String.join("\n\n", parts);
        return joined.length() <= MAX_CONTENT_LENGTH
                ? joined
                : joined.substring(0, MAX_CONTENT_LENGTH);
    }

    private String writeJson(Object value) {
        return JSON_MAPPER.writeValueAsString(value);
    }

    private List<RepurposedScriptSectionDto> readSections(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        return JSON_MAPPER.readValue(rawJson, SECTIONS_TYPE_REF);
    }

    private List<String> readHashtags(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        return JSON_MAPPER.readValue(rawJson, HASHTAGS_TYPE_REF);
    }

    private LibraryItemResponse toResponse(ContentLibraryItem item) {
        return new LibraryItemResponse(
                item.getId(),
                item.getUserId(),
                item.getTitle(),
                item.getContentType(),
                item.getContent(),
                item.getCreatedAt(),
                item.getUpdatedAt()
        );
    }

    private RepurposedLibraryItemResponse toRepurposedResponse(ContentLibraryItem item) {
        return new RepurposedLibraryItemResponse(
                item.getId(),
                item.getUserId(),
                item.getContentType(),
                item.getPlatform(),
                item.getSourceLibraryItemId(),
                item.getSourceType(),
                item.getTitle(),
                item.getHook(),
                readSections(item.getSectionsJson()),
                item.getBody(),
                item.getCaption(),
                item.getCallToAction(),
                readHashtags(item.getHashtagsJson()),
                item.getEstimatedDurationSeconds(),
                item.getContent(),
                item.getCreatedAt(),
                item.getUpdatedAt()
        );
    }
}
