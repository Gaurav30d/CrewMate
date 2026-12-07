package com.crewmate.content.repository;

import com.crewmate.content.entity.ProductionTask;
import com.crewmate.content.entity.TaskStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link ProductionTask} records scoped to the owning user.
 */
public interface ProductionTaskRepository
        extends JpaRepository<ProductionTask, UUID>, JpaSpecificationExecutor<ProductionTask> {

    Optional<ProductionTask> findByIdAndUserId(UUID id, UUID userId);

    Page<ProductionTask> findAllByUserIdAndStatusNotAndDueAtGreaterThanEqual(
            UUID userId,
            TaskStatus status,
            Instant dueAt,
            Pageable pageable
    );

    Page<ProductionTask> findAllByUserIdAndStatusNotAndDueAtLessThan(
            UUID userId,
            TaskStatus status,
            Instant dueAt,
            Pageable pageable
    );
}
