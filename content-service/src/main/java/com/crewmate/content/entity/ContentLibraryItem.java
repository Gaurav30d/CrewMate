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
 * Saved generated or repurposed content item owned by an authenticated creator.
 */
@Entity
@Table(
        name = "content_library_items",
        indexes = {
                @Index(name = "idx_library_user_id", columnList = "user_id"),
                @Index(name = "idx_library_user_type", columnList = "user_id, content_type"),
                @Index(name = "idx_library_user_platform", columnList = "user_id, platform"),
                @Index(name = "idx_library_user_source", columnList = "user_id, source_library_item_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class ContentLibraryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "content_type", nullable = false, length = 30)
    private ContentType contentType;

    @Column(nullable = false, length = 10000)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", length = 50, updatable = false)
    private RepurposedPlatform platform;

    @Column(name = "source_library_item_id", updatable = false)
    private UUID sourceLibraryItemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 30, updatable = false)
    private RepurposedSourceType sourceType;

    @Column(name = "hook", length = 1000)
    private String hook;

    @Column(name = "sections_json", columnDefinition = "TEXT")
    private String sectionsJson;

    @Column(name = "body", columnDefinition = "TEXT")
    private String body;

    @Column(name = "caption", columnDefinition = "TEXT")
    private String caption;

    @Column(name = "call_to_action", length = 1000)
    private String callToAction;

    @Column(name = "hashtags_json", columnDefinition = "TEXT")
    private String hashtagsJson;

    @Column(name = "estimated_duration_seconds")
    private Integer estimatedDurationSeconds;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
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
