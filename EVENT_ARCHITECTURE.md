# Event architecture

Kafka carries one event type: a task reminder that has become due.

```mermaid
sequenceDiagram
    participant S as Reminder scheduler
    participant DB as content DB
    participant P as Outbox publisher
    participant K as Kafka
    participant N as notification-service
    participant M as Email publisher
    S->>DB: mark task + insert outbox row (one transaction)
    P->>DB: claim rows (SKIP LOCKED)
    P->>K: send task-reminders (key = taskId)
    P->>DB: mark PUBLISHED
    K->>N: consume
    N->>N: insert notification + email row (one transaction)
    M->>N: claim email rows
    M->>M: fetch address from auth-service, send by SMTP
```

## Topics

| Topic | Partitions | Key | Purpose |
|---|---|---|---|
| `task-reminders` | 3 | task ID | Due reminders. The key keeps one task's events in order |
| `task-reminders-dlt` | 1 | original key | Events that could not be processed |

Consumer group: `crewmate-notification-group`. Topic auto-creation is off; `kafka-init` creates both topics.

## Payload

```json
{
  "eventId": "uuid", "taskId": "uuid", "userId": "uuid",
  "taskTitle": "Record intro", "dueAt": "instant", "reminderAt": "instant", "occurredAt": "instant",
  "eventType": "TaskReminderDue", "eventVersion": 1
}
```

It carries no email address, token or secret. The address is fetched from auth-service when the email is sent.

## Producer: transactional outbox

Writing to MySQL and Kafka cannot be one atomic step. The reminder is therefore written to `outbox_events` in the same transaction as the task update, and a separate publisher sends it.

- A unique key built from the task ID and reminder time prevents a reminder being queued twice.
- `SKIP LOCKED` lets several instances share the work without blocking.
- A send is attempted at most 5 times, with exponential backoff capped at 5 minutes, then marked `FAILED`.
- Rows stuck in `PROCESSING` for 2 minutes are recovered.

Tasks can still be created while Kafka is down; their reminders are sent after it recovers.

## Consumer: at-least-once with deduplication

Kafka may deliver an event more than once. A unique `event_id` on `notifications` and `email_deliveries` makes repeats harmless.

| Failure | Handling |
|---|---|
| Temporary, such as a database error | 2 retries, 1 second apart, then the DLT |
| Malformed JSON, unsupported version or type | Straight to the DLT |

A bad event does not block the events behind it.

## Email

Emails have their own outbox, so an SMTP outage never delays in-app notifications.

- Delivery is attempted at most 5 times, with backoff. Permanent failures are not retried.
- Rows keep being created while email is disabled. When it is enabled, those older than `EMAIL_MAX_AGE` (24 hours) are marked `FAILED` with an "Expired" reason instead of being sent late.
- If the service stops after SMTP accepts a message but before the row is updated, that email can be sent twice. SMTP offers no way to rule this out.

## Operating notes

- Nothing consumes the DLT automatically. Inspect it with:

  ```bash
  docker exec crewmate-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:19092 --topic task-reminders-dlt --from-beginning --timeout-ms 5000
  ```

- Published outbox rows are not purged.
