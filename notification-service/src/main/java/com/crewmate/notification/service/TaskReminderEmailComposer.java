package com.crewmate.notification.service;

import com.crewmate.notification.dto.TaskReminderEvent;
import org.springframework.stereotype.Component;

/**
 * Formats subject and plain-text email content for task reminder notifications.
 */
@Component
public class TaskReminderEmailComposer {

    private static final int MAX_SUBJECT_LENGTH = 200;
    private static final int MAX_BODY_LENGTH = 4000;

    public EmailContent compose(TaskReminderEvent event) {
        String title = event.taskTitle() != null ? event.taskTitle().trim() : "";
        String subject = truncate("Task Reminder: " + title, MAX_SUBJECT_LENGTH);
        String dueText = IstDateTimeFormatter.formatOrDefault(event.dueAt(), "Not specified");

        String rawBody = """
                Hello,

                This is a reminder from CrewMate for your upcoming production task:

                Task: %s
                Due Date: %s

                Please open CrewMate to review your production schedule and update your task progress.

                --
                CrewMate — AI Creator Workspace
                """.formatted(title, dueText);

        return new EmailContent(subject, truncate(rawBody.trim(), MAX_BODY_LENGTH));
    }

    private String truncate(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    public record EmailContent(String subject, String body) {
    }
}
