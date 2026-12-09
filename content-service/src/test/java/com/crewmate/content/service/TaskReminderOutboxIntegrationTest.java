package com.crewmate.content.service;

import com.crewmate.content.dto.ProductionTaskRequest;
import com.crewmate.content.dto.TaskReminderEvent;
import com.crewmate.content.entity.OutboxEvent;
import com.crewmate.content.entity.OutboxStatus;
import com.crewmate.content.entity.ProductionTask;
import com.crewmate.content.entity.TaskPriority;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.entity.TaskType;
import com.crewmate.content.repository.OutboxEventRepository;
import com.crewmate.content.repository.ProductionTaskRepository;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.reset;

@SpringBootTest
@EmbeddedKafka(topics = "task-reminders", partitions = 1)
@ActiveProfiles("test")
class TaskReminderOutboxIntegrationTest {

    @Autowired
    private ProductionTaskRepository productionTaskRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProductionTaskService productionTaskService;

    @Autowired
    private TaskReminderScheduler taskReminderScheduler;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Autowired
    private TaskReminderOutboxService outboxService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    private TaskReminderProducer taskReminderProducer;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    private final ObjectMapper objectMapper = JacksonMapperUtils.enhancedJsonMapper();

    @BeforeEach
    void setUp() {
        reset(taskReminderProducer);
        outboxEventRepository.deleteAll();
        productionTaskRepository.deleteAll();
    }

    @Test
    void schedulerAndPublisherDetectDueTasksIgnoreFutureAndCompletedAndPreventDuplicatesAcrossEdits()
            throws Exception {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        ProductionTask dueTask = saveTask(userId, "Due Thumbnail Task", TaskStatus.TODO, now.minusSeconds(60));
        ProductionTask futureTask = saveTask(userId, "Future Edit Task", TaskStatus.TODO, now.plusSeconds(3600));
        ProductionTask completedTask = saveTask(userId, "Completed Script Task", TaskStatus.COMPLETED, now.minusSeconds(120));

        int enqueued = taskReminderScheduler.enqueueDueReminders();
        assertThat(enqueued).isEqualTo(1);

        List<OutboxEvent> outboxRecords = outboxEventRepository.findAll();
        assertThat(outboxRecords).hasSize(1);
        OutboxEvent pending = outboxRecords.get(0);
        assertThat(pending.getTaskId()).isEqualTo(dueTask.getId());
        assertThat(pending.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(pending.getEventType()).isEqualTo(TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE);

        ProductionTask refreshedDue = productionTaskRepository.findById(dueTask.getId()).orElseThrow();
        ProductionTask refreshedFuture = productionTaskRepository.findById(futureTask.getId()).orElseThrow();
        ProductionTask refreshedCompleted = productionTaskRepository.findById(completedTask.getId()).orElseThrow();
        assertThat(refreshedDue.getReminderEnqueuedAt()).isNotNull();
        assertThat(refreshedFuture.getReminderEnqueuedAt()).isNull();
        assertThat(refreshedCompleted.getReminderEnqueuedAt()).isNull();

        // Non-reminder edit must not re-enqueue a reminder for the already-enqueued timestamp.
        productionTaskService.updateTask(
                userId,
                dueTask.getId(),
                new ProductionTaskRequest(
                        "Due Thumbnail Task Edited",
                        "Updated notes only",
                        TaskType.THUMBNAIL,
                        TaskPriority.HIGH,
                        TaskStatus.IN_PROGRESS,
                        null,
                        dueTask.getDueAt(),
                        dueTask.getReminderAt()
                )
        );
        assertThat(taskReminderScheduler.enqueueDueReminders()).isZero();
        assertThat(outboxEventRepository.count()).isEqualTo(1);

        // Publish outbox to EmbeddedKafka and verify broker message + PUBLISHED transition.
        int publishedCount = outboxPublisher.publishPendingEvents();
        assertThat(publishedCount).isEqualTo(1);

        OutboxEvent published = outboxEventRepository.findById(pending.getId()).orElseThrow();
        assertThat(published.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(published.getPublishedAt()).isNotNull();
        assertThat(published.getLastError()).isNull();

        // Subsequent publisher runs do not re-publish already PUBLISHED records.
        assertThat(outboxPublisher.publishPendingEvents()).isZero();

        Map<String, Object> consumerProps = KafkaTestUtils.consumerProps(
                embeddedKafkaBroker, "outbox-verify-" + UUID.randomUUID(), true
        );
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                consumerProps, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            embeddedKafkaBroker.consumeFromAnEmbeddedTopic(consumer, "task-reminders");
            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(
                    consumer, "task-reminders", Duration.ofSeconds(10)
            );
            assertThat(record.key()).isEqualTo(dueTask.getId().toString());
            JsonNode payload = objectMapper.readTree(record.value());
            assertThat(payload.get("eventId").asString()).isEqualTo(pending.getEventId().toString());
            assertThat(payload.get("taskId").asString()).isEqualTo(dueTask.getId().toString());
            assertThat(payload.get("userId").asString()).isEqualTo(userId.toString());
        }
    }

    @Test
    void failedKafkaPublishRetainsOutboxForRetryPreservesEventIdAndRecoversFromCrashRestart()
            throws Exception {
        UUID userId = UUID.randomUUID();
        ProductionTask task = saveTask(userId, "Retry Task", TaskStatus.TODO, Instant.now().minusSeconds(30));

        assertThat(taskReminderScheduler.enqueueDueReminders()).isEqualTo(1);
        OutboxEvent initialRecord = outboxEventRepository.findAll().get(0);
        UUID stableEventId = initialRecord.getEventId();

        // Attempt 1 fails: event must stay PENDING with incremented retryCount and stable eventId.
        CompletableFuture<?> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new TimeoutException("Broker temporarily down"));
        doReturn(failedFuture).when(taskReminderProducer).sendTaskReminder(any(TaskReminderEvent.class));

        assertThat(outboxPublisher.publishPendingEvents()).isZero();

        OutboxEvent afterFailure = outboxEventRepository.findById(initialRecord.getId()).orElseThrow();
        assertThat(afterFailure.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(afterFailure.getRetryCount()).isEqualTo(1);
        assertThat(afterFailure.getPublishedAt()).isNull();
        assertThat(afterFailure.getLastError()).contains("TimeoutException");
        assertThat(afterFailure.getEventId()).isEqualTo(stableEventId);

        // Simulate application restart while an event was stuck in PROCESSING (stale processingStartedAt).
        afterFailure.setStatus(OutboxStatus.PROCESSING);
        afterFailure.setProcessingStartedAt(Instant.now().minusSeconds(120));
        outboxEventRepository.saveAndFlush(afterFailure);

        // Restore real Kafka producer for recovery retry.
        reset(taskReminderProducer);

        int recoveredPublished = outboxPublisher.publishPendingEvents();
        assertThat(recoveredPublished).isEqualTo(1);

        OutboxEvent finalState = outboxEventRepository.findById(initialRecord.getId()).orElseThrow();
        assertThat(finalState.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(finalState.getEventId()).isEqualTo(stableEventId);
        assertThat(finalState.getPublishedAt()).isNotNull();
    }

    @Test
    void exhaustsMaxRetriesAndMarksOutboxEventFailed() {
        UUID userId = UUID.randomUUID();
        saveTask(userId, "Dead Broker Task", TaskStatus.TODO, Instant.now().minusSeconds(30));
        assertThat(taskReminderScheduler.enqueueDueReminders()).isEqualTo(1);

        OutboxEvent record = outboxEventRepository.findAll().get(0);

        CompletableFuture<?> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new TimeoutException("Persistent failure"));
        doReturn(failedFuture).when(taskReminderProducer).sendTaskReminder(any(TaskReminderEvent.class));

        // application-test.properties sets crewmate.outbox.max-retries=3
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThat(outboxPublisher.publishPendingEvents()).isZero();
            OutboxEvent updated = outboxEventRepository.findById(record.getId()).orElseThrow();
            if (attempt < 3) {
                updated.setNextAttemptAt(Instant.now().minusSeconds(1));
                outboxEventRepository.saveAndFlush(updated);
            }
        }

        OutboxEvent exhausted = outboxEventRepository.findById(record.getId()).orElseThrow();
        assertThat(exhausted.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(exhausted.getRetryCount()).isEqualTo(3);
        assertThat(exhausted.getPublishedAt()).isNull();

        // Subsequent poll must not pick up FAILED records again.
        assertThat(outboxPublisher.publishPendingEvents()).isZero();
    }

    @Test
    void concurrentClaimAttemptsDoNotClaimSameEventAndSkipLockedRows() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        saveTask(userId, "First Task", TaskStatus.TODO, now.minusSeconds(120));
        saveTask(userId, "Second Task", TaskStatus.TODO, now.minusSeconds(60));
        assertThat(taskReminderScheduler.enqueueDueReminders()).isEqualTo(2);

        List<OutboxEvent> allEvents = outboxEventRepository.findAll();
        allEvents.get(0).setNextAttemptAt(now.minusSeconds(120));
        allEvents.get(1).setNextAttemptAt(now.minusSeconds(60));
        outboxEventRepository.saveAllAndFlush(allEvents);

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        CountDownLatch firstLockedLatch = new CountDownLatch(1);
        CountDownLatch releaseFirstLatch = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<UUID> firstClaim = executor.submit(() -> txTemplate.execute(status -> {
                List<UUID> ids = outboxEventRepository.findDueCandidateIds(
                        OutboxStatus.PENDING, Instant.now(), 3, PageRequest.of(0, 1)
                );
                List<OutboxEvent> batch = outboxEventRepository.findDueForProcessing(
                        ids, OutboxStatus.PENDING, Instant.now(), 3
                );
                assertThat(batch).hasSize(1);
                OutboxEvent claimed = batch.get(0);
                claimed.setStatus(OutboxStatus.PROCESSING);
                claimed.setProcessingStartedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
                outboxEventRepository.saveAndFlush(claimed);
                firstLockedLatch.countDown();
                try {
                    assertThat(releaseFirstLatch.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return claimed.getId();
            }));

            assertThat(firstLockedLatch.await(5, TimeUnit.SECONDS)).isTrue();

            Future<List<OutboxEvent>> secondClaim = executor.submit(() ->
                    outboxService.claimPendingEvents(10, 3, Duration.ofSeconds(60))
            );

            // Second publisher skips locked row 1 without blocking and claims only row 2.
            List<OutboxEvent> secondBatch = secondClaim.get(5, TimeUnit.SECONDS);
            releaseFirstLatch.countDown();
            UUID firstId = firstClaim.get(5, TimeUnit.SECONDS);

            assertThat(secondBatch).hasSize(1);
            assertThat(secondBatch.get(0).getId()).isNotEqualTo(firstId);

            // Now with only one newly pending event locked by Thread 1, Thread 2 skips it and gets [].
            OutboxEvent extra = new OutboxEvent();
            extra.setEventId(UUID.randomUUID());
            extra.setTaskId(UUID.randomUUID());
            extra.setEventType("TaskReminderDue");
            extra.setPayload(secondBatch.get(0).getPayload());
            extra.setDedupeKey("TASK_REMINDER_DUE:extra:" + UUID.randomUUID());
            extra.setStatus(OutboxStatus.PENDING);
            extra.setRetryCount(0);
            extra.setNextAttemptAt(Instant.now().minusSeconds(10).truncatedTo(ChronoUnit.MILLIS));
            outboxEventRepository.saveAndFlush(extra);

            CountDownLatch singleLockedLatch = new CountDownLatch(1);
            CountDownLatch releaseSingleLatch = new CountDownLatch(1);
            Future<UUID> singleFirstClaim = executor.submit(() -> txTemplate.execute(status -> {
                List<UUID> ids = outboxEventRepository.findDueCandidateIds(
                        OutboxStatus.PENDING, Instant.now(), 3, PageRequest.of(0, 10)
                );
                List<OutboxEvent> batch = outboxEventRepository.findDueForProcessing(
                        ids, OutboxStatus.PENDING, Instant.now(), 3
                );
                assertThat(batch).hasSize(1);
                OutboxEvent claimed = batch.get(0);
                claimed.setStatus(OutboxStatus.PROCESSING);
                claimed.setProcessingStartedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
                outboxEventRepository.saveAndFlush(claimed);
                singleLockedLatch.countDown();
                try {
                    assertThat(releaseSingleLatch.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return claimed.getId();
            }));

            assertThat(singleLockedLatch.await(5, TimeUnit.SECONDS)).isTrue();
            Future<List<OutboxEvent>> emptyConcurrentClaim = executor.submit(() ->
                    outboxService.claimPendingEvents(10, 3, Duration.ofSeconds(60))
            );
            assertThat(emptyConcurrentClaim.get(5, TimeUnit.SECONDS)).isEmpty();
            releaseSingleLatch.countDown();
            assertThat(singleFirstClaim.get(5, TimeUnit.SECONDS)).isEqualTo(extra.getId());
        }
    }

    @Test
    void onlyProcessingRecordsTransitionAndStaleClaimCannotOverwriteNewerPublisher() {
        UUID userId = UUID.randomUUID();
        saveTask(userId, "State Guard Task", TaskStatus.TODO, Instant.now().minusSeconds(60));
        assertThat(taskReminderScheduler.enqueueDueReminders()).isEqualTo(1);

        OutboxEvent pending = outboxEventRepository.findAll().get(0);
        UUID eventId = pending.getEventId();
        String dedupeKey = pending.getDedupeKey();

        // PENDING cannot be marked PUBLISHED or FAILED directly.
        assertThat(outboxService.markPublished(pending.getId())).isFalse();
        assertThat(outboxService.markPublishFailed(
                pending.getId(), new RuntimeException("Ignored"), 3, 100L)).isFalse();
        OutboxEvent stillPending = outboxEventRepository.findById(pending.getId()).orElseThrow();
        assertThat(stillPending.getStatus()).isEqualTo(OutboxStatus.PENDING);

        // Publisher A claims event at retryCount=0, startedAt=T1.
        List<OutboxEvent> claimA = outboxService.claimPendingEvents(10, 3, Duration.ofSeconds(60));
        assertThat(claimA).hasSize(1);
        OutboxEvent recordA = claimA.get(0);
        int retryCountA = recordA.getRetryCount();
        Instant startedAtA = recordA.getProcessingStartedAt();

        // Simulate A stalling past stale timeout so Publisher B recovers & reclaims at retryCount=1, startedAt=T2.
        recordA.setProcessingStartedAt(Instant.now().minusSeconds(120).truncatedTo(ChronoUnit.MILLIS));
        outboxEventRepository.saveAndFlush(recordA);

        List<OutboxEvent> claimB = outboxService.claimPendingEvents(10, 3, Duration.ofSeconds(60));
        assertThat(claimB).hasSize(1);
        OutboxEvent recordB = claimB.get(0);
        assertThat(recordB.getRetryCount()).isEqualTo(retryCountA + 1);

        // Old Publisher A waking up must NOT overwrite Publisher B's PROCESSING state.
        assertThat(outboxService.markPublished(recordA.getId(), retryCountA, startedAtA)).isFalse();
        assertThat(outboxService.markPublishFailed(
                recordA.getId(), retryCountA, startedAtA, new RuntimeException("Stale"), 3, 100L)).isFalse();

        // Publisher B succeeds cleanly and clears processingStartedAt while preserving eventId & dedupeKey.
        assertThat(outboxService.markPublished(
                recordB.getId(), recordB.getRetryCount(), recordB.getProcessingStartedAt())).isTrue();

        OutboxEvent published = outboxEventRepository.findById(recordB.getId()).orElseThrow();
        assertThat(published.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(published.getProcessingStartedAt()).isNull();
        assertThat(published.getPublishedAt()).isNotNull();
        assertThat(published.getEventId()).isEqualTo(eventId);
        assertThat(published.getDedupeKey()).isEqualTo(dedupeKey);

        // Published records can never be transitioned back to PENDING or FAILED.
        assertThat(outboxService.markPublishFailed(
                published.getId(), new RuntimeException("Late failure"), 3, 100L)).isFalse();
        assertThat(outboxService.markPublished(published.getId())).isFalse();
        assertThat(outboxEventRepository.findById(published.getId()).orElseThrow().getStatus())
                .isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void activeProcessingIsNotReclaimedAndStaleAtMaxRetriesBecomesFailedWithErrorContext() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        saveTask(userId, "Active Processing Task", TaskStatus.TODO, now.minusSeconds(120));
        saveTask(userId, "Abandoned Final Attempt Task", TaskStatus.TODO, now.minusSeconds(60));
        assertThat(taskReminderScheduler.enqueueDueReminders()).isEqualTo(2);

        List<OutboxEvent> records = outboxEventRepository.findAll();
        OutboxEvent active = records.get(0);
        active.setStatus(OutboxStatus.PROCESSING);
        active.setProcessingStartedAt(now.minusSeconds(5));
        outboxEventRepository.saveAndFlush(active);

        OutboxEvent staleFinal = records.get(1);
        staleFinal.setStatus(OutboxStatus.PROCESSING);
        staleFinal.setRetryCount(2);
        staleFinal.setProcessingStartedAt(now.minusSeconds(120));
        staleFinal.setLastError("Previous Kafka timeout");
        outboxEventRepository.saveAndFlush(staleFinal);

        List<OutboxEvent> claimed = outboxService.claimPendingEvents(10, 3, Duration.ofSeconds(60));
        assertThat(claimed).isEmpty();

        OutboxEvent refreshedActive = outboxEventRepository.findById(active.getId()).orElseThrow();
        assertThat(refreshedActive.getStatus()).isEqualTo(OutboxStatus.PROCESSING);
        assertThat(refreshedActive.getRetryCount()).isZero();

        OutboxEvent refreshedStale = outboxEventRepository.findById(staleFinal.getId()).orElseThrow();
        assertThat(refreshedStale.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(refreshedStale.getRetryCount()).isEqualTo(3);
        assertThat(refreshedStale.getProcessingStartedAt()).isNull();
        assertThat(refreshedStale.getLastError()).contains("Previous Kafka timeout");
    }

    @Test
    void failedPublicationRetriesAfterBackoffExpiresAndCapsBackoffAtFiveMinutes() throws Exception {
        UUID userId = UUID.randomUUID();
        saveTask(userId, "Backoff Task", TaskStatus.TODO, Instant.now().minusSeconds(60));
        assertThat(taskReminderScheduler.enqueueDueReminders()).isEqualTo(1);

        OutboxEvent record = outboxEventRepository.findAll().get(0);
        UUID stableEventId = record.getEventId();

        // Fail first attempt: backoff is 100ms in test config.
        CompletableFuture<?> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new TimeoutException("Transient failure"));
        doReturn(failedFuture).when(taskReminderProducer).sendTaskReminder(any(TaskReminderEvent.class));

        assertThat(outboxPublisher.publishPendingEvents()).isZero();
        // Immediate poll before backoff expires must not claim the event yet.
        assertThat(outboxPublisher.publishPendingEvents()).isZero();

        // Verify backoff cap at 5 minutes (300s) for high attempt counts.
        OutboxEvent highRetryCheck = outboxEventRepository.findById(record.getId()).orElseThrow();
        Instant beforeCapCheck = Instant.now();
        highRetryCheck.setStatus(OutboxStatus.PROCESSING);
        highRetryCheck.setRetryCount(8);
        highRetryCheck.setProcessingStartedAt(beforeCapCheck.truncatedTo(ChronoUnit.MILLIS));
        outboxEventRepository.saveAndFlush(highRetryCheck);
        assertThat(outboxService.markPublishFailed(
                highRetryCheck.getId(), 8, highRetryCheck.getProcessingStartedAt(),
                new TimeoutException("Cap check"), 20, 5000L)).isTrue();
        OutboxEvent cappedRecord = outboxEventRepository.findById(record.getId()).orElseThrow();
        long scheduledDelayMs = Duration.between(beforeCapCheck, cappedRecord.getNextAttemptAt()).toMillis();
        assertThat(scheduledDelayMs).isBetween(295_000L, 301_000L);

        // Restore ready state after short test backoff and confirm retry publishes same eventId.
        cappedRecord.setRetryCount(1);
        cappedRecord.setNextAttemptAt(Instant.now().plusMillis(100).truncatedTo(ChronoUnit.MILLIS));
        outboxEventRepository.saveAndFlush(cappedRecord);

        reset(taskReminderProducer);
        Thread.sleep(150);

        assertThat(outboxPublisher.publishPendingEvents()).isEqualTo(1);
        OutboxEvent published = outboxEventRepository.findById(record.getId()).orElseThrow();
        assertThat(published.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(published.getEventId()).isEqualTo(stableEventId);
        assertThat(published.getProcessingStartedAt()).isNull();
    }

    private ProductionTask saveTask(UUID userId, String title, TaskStatus status, Instant reminderAt) {
        ProductionTask task = new ProductionTask();
        task.setUserId(userId);
        task.setTitle(title);
        task.setTaskType(TaskType.THUMBNAIL);
        task.setPriority(TaskPriority.MEDIUM);
        task.setStatus(status);
        task.setDueAt(reminderAt.plusSeconds(3600));
        task.setReminderAt(reminderAt);
        return productionTaskRepository.saveAndFlush(task);
    }
}
