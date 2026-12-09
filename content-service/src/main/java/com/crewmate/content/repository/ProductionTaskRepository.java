package com.crewmate.content.repository;

import com.crewmate.content.entity.ProductionTask;
import com.crewmate.content.entity.TaskStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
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

    @Query("""
            SELECT t.id FROM ProductionTask t
            WHERE t.reminderAt IS NOT NULL
              AND t.reminderAt <= :now
              AND t.status <> :completedStatus
              AND t.reminderEnqueuedAt IS NULL
            ORDER BY t.reminderAt ASC
            """)
    List<UUID> findDueTaskIdsForReminder(
            @Param("completedStatus") TaskStatus completedStatus,
            @Param("now") Instant now,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM ProductionTask t WHERE t.id = :id")
    Optional<ProductionTask> findByIdForUpdate(@Param("id") UUID id);
}
