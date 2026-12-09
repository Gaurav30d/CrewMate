package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.ProductionTaskRequest;
import com.crewmate.content.dto.ProductionTaskResponse;
import com.crewmate.content.dto.UpdateTaskStatusRequest;
import com.crewmate.content.entity.ProductionTask;
import com.crewmate.content.entity.TaskPriority;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.entity.TaskType;
import com.crewmate.content.repository.CalendarEntryRepository;
import com.crewmate.content.repository.ProductionTaskRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Handles CRUD, reminder validation, and status queries for production tasks scoped to the authenticated user.
 */
@Service
public class ProductionTaskService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ProductionTaskRepository productionTaskRepository;
    private final CalendarEntryRepository calendarEntryRepository;

    public ProductionTaskService(
            ProductionTaskRepository productionTaskRepository,
            CalendarEntryRepository calendarEntryRepository
    ) {
        this.productionTaskRepository = productionTaskRepository;
        this.calendarEntryRepository = calendarEntryRepository;
    }

    @Transactional
    public ProductionTaskResponse createTask(UUID userId, ProductionTaskRequest request) {
        validateCalendarOwnership(userId, request.calendarEntryId());

        ProductionTask task = new ProductionTask();
        task.setUserId(userId);
        task.setTitle(request.title());
        task.setDescription(request.description());
        task.setTaskType(request.taskType());
        task.setPriority(request.priority());
        task.setStatus(request.status() != null ? request.status() : TaskStatus.TODO);
        task.setCalendarEntryId(request.calendarEntryId());
        task.setDueAt(request.dueAt());
        task.setReminderAt(request.reminderAt());

        ProductionTask saved = productionTaskRepository.saveAndFlush(task);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductionTaskResponse> listTasks(
            UUID userId,
            TaskStatus status,
            TaskPriority priority,
            TaskType taskType,
            int page,
            int size
    ) {
        Pageable pageable = buildDueAtAscendingPageable(page, size, true);
        Page<ProductionTask> tasksPage = productionTaskRepository.findAll(
                buildFilterSpecification(userId, status, priority, taskType),
                pageable
        );
        return toPagedResponse(tasksPage);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductionTaskResponse> listUpcomingTasks(UUID userId, int page, int size) {
        Pageable pageable = buildDueAtAscendingPageable(page, size, false);
        Page<ProductionTask> tasksPage = productionTaskRepository
                .findAllByUserIdAndStatusNotAndDueAtGreaterThanEqual(
                        userId,
                        TaskStatus.COMPLETED,
                        Instant.now(),
                        pageable
                );
        return toPagedResponse(tasksPage);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductionTaskResponse> listOverdueTasks(UUID userId, int page, int size) {
        Pageable pageable = buildDueAtAscendingPageable(page, size, false);
        Page<ProductionTask> tasksPage = productionTaskRepository
                .findAllByUserIdAndStatusNotAndDueAtLessThan(
                        userId,
                        TaskStatus.COMPLETED,
                        Instant.now(),
                        pageable
                );
        return toPagedResponse(tasksPage);
    }

    @Transactional(readOnly = true)
    public ProductionTaskResponse getTask(UUID userId, UUID taskId) {
        ProductionTask task = findOwnedTask(userId, taskId);
        return toResponse(task);
    }

    @Transactional
    public ProductionTaskResponse updateTask(UUID userId, UUID taskId, ProductionTaskRequest request) {
        ProductionTask task = findOwnedTask(userId, taskId);
        validateCalendarOwnership(userId, request.calendarEntryId());

        task.setTitle(request.title());
        task.setDescription(request.description());
        task.setTaskType(request.taskType());
        task.setPriority(request.priority());
        if (request.status() != null) {
            task.setStatus(request.status());
        }
        Instant previousReminderAt = task.getReminderAt();
        task.setCalendarEntryId(request.calendarEntryId());
        task.setDueAt(request.dueAt());
        task.setReminderAt(request.reminderAt());
        // Preserve reminderEnqueuedAt when reminderAt is unchanged so non-reminder edits never re-enqueue.
        if (!Objects.equals(previousReminderAt, request.reminderAt())) {
            task.setReminderEnqueuedAt(null);
        }

        ProductionTask updated = productionTaskRepository.saveAndFlush(task);
        return toResponse(updated);
    }

    @Transactional
    public ProductionTaskResponse updateStatus(UUID userId, UUID taskId, UpdateTaskStatusRequest request) {
        ProductionTask task = findOwnedTask(userId, taskId);
        task.setStatus(request.status());

        ProductionTask updated = productionTaskRepository.saveAndFlush(task);
        return toResponse(updated);
    }

    @Transactional
    public void deleteTask(UUID userId, UUID taskId) {
        ProductionTask task = findOwnedTask(userId, taskId);
        productionTaskRepository.delete(task);
    }

    private ProductionTask findOwnedTask(UUID userId, UUID taskId) {
        return productionTaskRepository.findByIdAndUserId(taskId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Production task not found"));
    }

    private void validateCalendarOwnership(UUID userId, UUID calendarEntryId) {
        if (calendarEntryId != null && calendarEntryRepository.findByIdAndUserId(calendarEntryId, userId).isEmpty()) {
            throw new ResourceNotFoundException("Referenced calendar entry not found");
        }
    }

    private Pageable buildDueAtAscendingPageable(int page, int size, boolean nullsLast) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Sort.Order dueAtOrder = nullsLast
                ? Sort.Order.asc("dueAt").nullsLast()
                : Sort.Order.asc("dueAt");
        return PageRequest.of(safePage, safeSize, Sort.by(dueAtOrder, Sort.Order.asc("createdAt")));
    }

    private Specification<ProductionTask> buildFilterSpecification(
            UUID userId,
            TaskStatus status,
            TaskPriority priority,
            TaskType taskType
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("userId"), userId));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (priority != null) {
                predicates.add(cb.equal(root.get("priority"), priority));
            }
            if (taskType != null) {
                predicates.add(cb.equal(root.get("taskType"), taskType));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private PagedResponse<ProductionTaskResponse> toPagedResponse(Page<ProductionTask> tasksPage) {
        return new PagedResponse<>(
                tasksPage.getContent().stream().map(this::toResponse).toList(),
                tasksPage.getNumber(),
                tasksPage.getSize(),
                tasksPage.getTotalElements(),
                tasksPage.getTotalPages(),
                tasksPage.isLast()
        );
    }

    private ProductionTaskResponse toResponse(ProductionTask task) {
        return new ProductionTaskResponse(
                task.getId(),
                task.getUserId(),
                task.getTitle(),
                task.getDescription(),
                task.getTaskType(),
                task.getPriority(),
                task.getStatus(),
                task.getCalendarEntryId(),
                task.getDueAt(),
                task.getReminderAt(),
                task.getCreatedAt(),
                task.getUpdatedAt()
        );
    }
}
