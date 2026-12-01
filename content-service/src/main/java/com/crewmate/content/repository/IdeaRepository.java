package com.crewmate.content.repository;

import com.crewmate.content.entity.Idea;
import com.crewmate.content.entity.IdeaStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link Idea} entities scoped to the owning user.
 */
public interface IdeaRepository extends JpaRepository<Idea, UUID> {

    Page<Idea> findAllByUserId(UUID userId, Pageable pageable);

    Page<Idea> findAllByUserIdAndStatus(UUID userId, IdeaStatus status, Pageable pageable);

    Optional<Idea> findByIdAndUserId(UUID id, UUID userId);
}
