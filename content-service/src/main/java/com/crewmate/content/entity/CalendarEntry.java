package com.crewmate.content.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Scheduled content calendar entry owned by an authenticated creator.
 */
@Entity
@Table(
        name = "calendar_entries",
        indexes = {
                @Index(name = "idx_calendar_user_id", columnList = "user_id"),
                @Index(name = "idx_calendar_user_scheduled", columnList = "user_id, scheduled_at"),
                @Index(name = "idx_calendar_user_status_scheduled", columnList = "user_id, status, scheduled_at")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class CalendarEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Column(length = 100)
    private String platform;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CalendarStatus status;

    @Column(name = "idea_id")
    private UUID ideaId;

    @Column(name = "library_item_id")
    private UUID libraryItemId;

    @Column(length = 2000)
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.status == null) {
            this.status = CalendarStatus.PLANNED;
        }
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
