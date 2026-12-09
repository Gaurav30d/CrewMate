package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.ProductionTaskRequest;
import com.crewmate.content.dto.ProductionTaskResponse;
import com.crewmate.content.dto.UpdateTaskStatusRequest;
import com.crewmate.content.entity.CalendarEntry;
import com.crewmate.content.entity.ProductionTask;
import com.crewmate.content.entity.TaskPriority;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.entity.TaskType;
import com.crewmate.content.repository.CalendarEntryRepository;
import com.crewmate.content.repository.ProductionTaskRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductionTaskServiceTest {

    @Mock
    private ProductionTaskRepository productionTaskRepository;

    @Mock
    private CalendarEntryRepository calendarEntryRepository;

    @InjectMocks
    private ProductionTaskService productionTaskService;

    @Test
    void createTaskValidatesCalendarOwnershipAndDefaultsStatusToTodo() {
        UUID userId = UUID.randomUUID();
        UUID calendarEntryId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        Instant dueAt = Instant.parse("2026-12-15T12:00:00Z");
        Instant reminderAt = Instant.parse("2026-12-15T09:00:00Z");

        when(calendarEntryRepository.findByIdAndUserId(calendarEntryId, userId))
                .thenReturn(Optional.of(new CalendarEntry()));
        when(productionTaskRepository.saveAndFlush(any(ProductionTask.class))).thenAnswer(invocation -> {
            ProductionTask entity = invocation.getArgument(0);
            entity.setId(taskId);
            entity.setCreatedAt(Instant.now());
            entity.setUpdatedAt(Instant.now());
            return entity;
        });

        ProductionTaskRequest request = new ProductionTaskRequest(
                "  Record A-Roll  ",
                "  Use 50mm lens  ",
                TaskType.RECORD,
                TaskPriority.HIGH,
                null,
                calendarEntryId,
                dueAt,
                reminderAt
        );

        ProductionTaskResponse response = productionTaskService.createTask(userId, request);

        assertThat(response.id()).isEqualTo(taskId);
        assertThat(response.title()).isEqualTo("Record A-Roll");
        assertThat(response.description()).isEqualTo("Use 50mm lens");
        assertThat(response.taskType()).isEqualTo(TaskType.RECORD);
        assertThat(response.priority()).isEqualTo(TaskPriority.HIGH);
        assertThat(response.status()).isEqualTo(TaskStatus.TODO);
        assertThat(response.calendarEntryId()).isEqualTo(calendarEntryId);
        assertThat(response.dueAt()).isEqualTo(dueAt);
        assertThat(response.reminderAt()).isEqualTo(reminderAt);
    }

    @Test
    void createTaskRejectsForeignOrMissingCalendarEntry() {
        UUID userId = UUID.randomUUID();
        UUID foreignCalendarId = UUID.randomUUID();
        when(calendarEntryRepository.findByIdAndUserId(foreignCalendarId, userId)).thenReturn(Optional.empty());

        ProductionTaskRequest request = new ProductionTaskRequest(
                "Edit video",
                null,
                TaskType.EDIT,
                TaskPriority.MEDIUM,
                null,
                foreignCalendarId,
                null,
                null
        );

        assertThatThrownBy(() -> productionTaskService.createTask(userId, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Referenced calendar entry not found");

        verify(productionTaskRepository, never()).saveAndFlush(any());
    }

    @Test
    void listUpcomingAndOverdueScopeByUserAndIncompleteStatusSortedAscending() {
        UUID userId = UUID.randomUUID();
        when(productionTaskRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        when(productionTaskRepository.findAllByUserIdAndStatusNotAndDueAtGreaterThanEqual(
                eq(userId), eq(TaskStatus.COMPLETED), any(Instant.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        when(productionTaskRepository.findAllByUserIdAndStatusNotAndDueAtLessThan(
                eq(userId), eq(TaskStatus.COMPLETED), any(Instant.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        productionTaskService.listTasks(userId, TaskStatus.TODO, TaskPriority.HIGH, TaskType.SCRIPT, -1, 500);
        productionTaskService.listUpcomingTasks(userId, 0, 10);
        productionTaskService.listOverdueTasks(userId, 0, 10);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(productionTaskRepository).findAll(any(Specification.class), pageableCaptor.capture());
        Pageable listPageable = pageableCaptor.getValue();
        assertThat(listPageable.getPageNumber()).isZero();
        assertThat(listPageable.getPageSize()).isEqualTo(100);
        assertThat(listPageable.getSort().getOrderFor("dueAt").getDirection()).isEqualTo(Sort.Direction.ASC);
        assertThat(listPageable.getSort().getOrderFor("dueAt").getNullHandling()).isEqualTo(Sort.NullHandling.NULLS_LAST);

        verify(productionTaskRepository).findAllByUserIdAndStatusNotAndDueAtGreaterThanEqual(
                eq(userId), eq(TaskStatus.COMPLETED), any(Instant.class), any(Pageable.class));
        verify(productionTaskRepository).findAllByUserIdAndStatusNotAndDueAtLessThan(
                eq(userId), eq(TaskStatus.COMPLETED), any(Instant.class), any(Pageable.class));
    }

    @Test
    void updateStatusAndDeleteThrowNotFoundForUnownedTask() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        when(productionTaskRepository.findByIdAndUserId(taskId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productionTaskService.updateStatus(
                userId,
                taskId,
                new UpdateTaskStatusRequest(TaskStatus.COMPLETED)
        ))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Production task not found");

        assertThatThrownBy(() -> productionTaskService.deleteTask(userId, taskId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Production task not found");
    }

    @Test
    void updateTaskPreservesReminderEnqueuedAtWhenReminderUnchangedAndResetsWhenChanged() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        Instant initialReminder = Instant.parse("2026-12-10T09:00:00Z");
        Instant enqueuedAt = Instant.parse("2026-12-10T09:00:05Z");

        ProductionTask existing = new ProductionTask();
        existing.setId(taskId);
        existing.setUserId(userId);
        existing.setTitle("Original Title");
        existing.setTaskType(TaskType.SCRIPT);
        existing.setPriority(TaskPriority.MEDIUM);
        existing.setStatus(TaskStatus.TODO);
        existing.setReminderAt(initialReminder);
        existing.setReminderEnqueuedAt(enqueuedAt);

        when(productionTaskRepository.findByIdAndUserId(taskId, userId)).thenReturn(Optional.of(existing));
        when(productionTaskRepository.saveAndFlush(any(ProductionTask.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ProductionTaskRequest unchangedReminderEdit = new ProductionTaskRequest(
                "Updated Title",
                "Edited notes",
                TaskType.SCRIPT,
                TaskPriority.HIGH,
                TaskStatus.IN_PROGRESS,
                null,
                null,
                initialReminder
        );
        productionTaskService.updateTask(userId, taskId, unchangedReminderEdit);
        assertThat(existing.getReminderEnqueuedAt()).isEqualTo(enqueuedAt);

        Instant newReminder = Instant.parse("2026-12-12T10:00:00Z");
        ProductionTaskRequest rescheduledReminderEdit = new ProductionTaskRequest(
                "Updated Title",
                "Rescheduled",
                TaskType.SCRIPT,
                TaskPriority.HIGH,
                TaskStatus.IN_PROGRESS,
                null,
                null,
                newReminder
        );
        productionTaskService.updateTask(userId, taskId, rescheduledReminderEdit);
        assertThat(existing.getReminderEnqueuedAt()).isNull();
    }
}
