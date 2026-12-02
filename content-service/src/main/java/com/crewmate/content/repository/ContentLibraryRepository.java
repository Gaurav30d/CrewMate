package com.crewmate.content.repository;

import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link ContentLibraryItem} entities scoped to the owning user.
 */
public interface ContentLibraryRepository extends JpaRepository<ContentLibraryItem, UUID> {

    Page<ContentLibraryItem> findAllByUserId(UUID userId, Pageable pageable);

    Page<ContentLibraryItem> findAllByUserIdAndContentType(UUID userId, ContentType contentType, Pageable pageable);

    Optional<ContentLibraryItem> findByIdAndUserId(UUID id, UUID userId);
}
