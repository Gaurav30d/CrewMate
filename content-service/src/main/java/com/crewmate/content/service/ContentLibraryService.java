package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.CreateLibraryItemRequest;
import com.crewmate.content.dto.LibraryItemResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.UpdateLibraryItemRequest;
import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.repository.ContentLibraryRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Handles Content Library CRUD operations scoped strictly to the authenticated creator.
 */
@Service
public class ContentLibraryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ContentLibraryRepository contentLibraryRepository;

    public ContentLibraryService(ContentLibraryRepository contentLibraryRepository) {
        this.contentLibraryRepository = contentLibraryRepository;
    }

    @Transactional
    public LibraryItemResponse saveItem(UUID userId, CreateLibraryItemRequest request) {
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
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<ContentLibraryItem> itemPage = contentType != null
                ? contentLibraryRepository.findAllByUserIdAndContentType(userId, contentType, pageable)
                : contentLibraryRepository.findAllByUserId(userId, pageable);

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

    private ContentLibraryItem findOwnedItem(UUID userId, UUID itemId) {
        return contentLibraryRepository.findByIdAndUserId(itemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Content item not found"));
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
}
