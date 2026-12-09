package com.crewmate.content.service;

import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.repository.ProductionTaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskReminderSchedulerTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-09T12:00:00Z");

    @Mock
    private ProductionTaskRepository productionTaskRepository;

    @Mock
    private TaskReminderOutboxService outboxService;

    private TaskReminderScheduler scheduler;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        scheduler = new TaskReminderScheduler(productionTaskRepository, outboxService, fixedClock, 25);
    }

    @Test
    void enqueueDueRemindersQueriesIncompleteTasksAndContinuesOnDuplicateConstraintRace() {
        UUID firstTaskId = UUID.randomUUID();
        UUID secondTaskId = UUID.randomUUID();

        when(productionTaskRepository.findDueTaskIdsForReminder(
                TaskStatus.COMPLETED, FIXED_NOW, PageRequest.of(0, 25)))
                .thenReturn(List.of(firstTaskId, secondTaskId));
        when(outboxService.enqueueDueReminder(firstTaskId, FIXED_NOW))
                .thenThrow(new DataIntegrityViolationException("uk_outbox_events_dedupe_key"));
        when(outboxService.enqueueDueReminder(secondTaskId, FIXED_NOW)).thenReturn(true);

        int count = scheduler.enqueueDueReminders();

        assertThat(count).isEqualTo(1);
        verify(outboxService).enqueueDueReminder(firstTaskId, FIXED_NOW);
        verify(outboxService).enqueueDueReminder(secondTaskId, FIXED_NOW);
    }
}
