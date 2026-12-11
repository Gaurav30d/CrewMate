package com.crewmate.content.repository;

import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link ContentLibraryItem} entities scoped to the owning user.
 */
public interface ContentLibraryRepository
        extends JpaRepository<ContentLibraryItem, UUID>, JpaSpecificationExecutor<ContentLibraryItem> {

    Page<ContentLibraryItem> findAllByUserId(UUID userId, Pageable pageable);

    Page<ContentLibraryItem> findAllByUserIdAndContentType(UUID userId, ContentType contentType, Pageable pageable);

    Page<ContentLibraryItem> findAllByUserIdAndContentTypeIn(
            UUID userId,
            Collection<ContentType> contentTypes,
            Pageable pageable
    );

    Optional<ContentLibraryItem> findByIdAndUserId(UUID id, UUID userId);

    Optional<ContentLibraryItem> findByIdAndUserIdAndContentType(UUID id, UUID userId, ContentType contentType);
}
