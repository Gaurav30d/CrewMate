package com.crewmate.content.service;

import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.repository.ProductionTaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Periodically scans for due production task reminders and enqueues them into the transactional outbox.
 */
@Service
public class TaskReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(TaskReminderScheduler.class);

    private final ProductionTaskRepository productionTaskRepository;
    private final TaskReminderOutboxService outboxService;
    private final Clock clock;
    private final int batchSize;

    public TaskReminderScheduler(
            ProductionTaskRepository productionTaskRepository,
            TaskReminderOutboxService outboxService,
            Clock clock,
            @Value("${crewmate.reminders.batch-size:50}") int batchSize
    ) {
        this.productionTaskRepository = productionTaskRepository;
        this.outboxService = outboxService;
        this.clock = clock;
        this.batchSize = Math.max(batchSize, 1);
    }

    @Scheduled(fixedDelayString = "${crewmate.reminders.poll-interval-ms:30000}")
    public void pollDueReminders() {
        enqueueDueReminders();
    }

    /**
     * Finds incomplete tasks whose {@code reminderAt} is due and enqueues each once in its own transaction.
     *
     * @return number of newly enqueued reminder outbox records
     */
    public int enqueueDueReminders() {
        Instant now = clock.instant();
        List<UUID> dueTaskIds = productionTaskRepository.findDueTaskIdsForReminder(
                TaskStatus.COMPLETED,
                now,
                PageRequest.of(0, batchSize)
        );

        int enqueuedCount = 0;
        for (UUID taskId : dueTaskIds) {
            try {
                if (outboxService.enqueueDueReminder(taskId, now)) {
                    enqueuedCount++;
                }
            } catch (DataIntegrityViolationException ex) {
                log.info("Skipped duplicate reminder outbox entry for taskId={}", taskId);
            }
        }
        return enqueuedCount;
    }
}
