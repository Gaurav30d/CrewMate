package com.crewmate.notification.service;

import com.crewmate.notification.dto.TaskReminderEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TaskReminderEmailComposerTest {

    private final TaskReminderEmailComposer composer = new TaskReminderEmailComposer();

    @Test
    void composesSubjectAndFormatsDueDateInIstPreservingTemplateContent() {
        Instant dueAt = Instant.parse("2026-12-09T13:05:00Z");
        TaskReminderEvent event = buildEvent("  Edit Launch Trailer  ", dueAt);

        TaskReminderEmailComposer.EmailContent content = composer.compose(event);

        assertThat(content.subject()).isEqualTo("Task Reminder: Edit Launch Trailer");
        assertThat(content.body()).isEqualTo("""
                Hello,

                This is a reminder from CrewMate for your upcoming production task:

                Task: Edit Launch Trailer
                Due Date: December 9, 2026 at 6:35 PM IST

                Please open CrewMate to review your production schedule and update your task progress.

                --
                CrewMate — AI Creator Workspace""");
    }

    @Test
    void convertsNearMidnightUtcTimestampToNextCalendarDateInIst() {
        Instant nearMidnightUtc = Instant.parse("2026-12-09T20:15:00Z");
        TaskReminderEmailComposer.EmailContent afterMidnightContent =
                composer.compose(buildEvent("Morning Upload", nearMidnightUtc));

        assertThat(afterMidnightContent.body())
                .contains("Due Date: December 10, 2026 at 1:45 AM IST");

        Instant exactMidnightIst = Instant.parse("2026-12-10T18:30:00Z");
        TaskReminderEmailComposer.EmailContent midnightContent =
                composer.compose(buildEvent("Midnight Check", exactMidnightIst));

        assertThat(midnightContent.body())
                .contains("Due Date: December 11, 2026 at 12:00 AM IST");
    }

    @Test
    void handlesMissingDueDateAndTruncatesLongSubjectSafely() {
        String longTitle = "A".repeat(200);
        TaskReminderEmailComposer.EmailContent content = composer.compose(buildEvent(longTitle, null));

        assertThat(content.subject()).hasSize(200).startsWith("Task Reminder: ");
        assertThat(content.body())
                .contains("Hello,")
                .contains(longTitle)
                .contains("Due Date: Not specified")
                .contains("CrewMate — AI Creator Workspace");
    }

    private TaskReminderEvent buildEvent(String taskTitle, Instant dueAt) {
        return new TaskReminderEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                taskTitle,
                dueAt,
                Instant.now(),
                Instant.now(),
                TaskReminderEvent.EVENT_TYPE_TASK_REMINDER_DUE,
                TaskReminderEvent.SUPPORTED_EVENT_VERSION
        );
    }
}
