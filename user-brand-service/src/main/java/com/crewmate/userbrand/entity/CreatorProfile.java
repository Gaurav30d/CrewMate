package com.crewmate.userbrand.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Persistent creator and brand profile owned by a single authenticated user.
 */
@Entity
@Table(
        name = "creator_profiles",
        uniqueConstraints = @UniqueConstraint(name = "uk_creator_profiles_user_id", columnNames = "user_id")
)
@Getter
@Setter
@NoArgsConstructor
public class CreatorProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(length = 1000)
    private String bio;

    @Column(nullable = false, length = 150)
    private String niche;

    @Column(nullable = false, length = 50)
    private String language;

    @Column(name = "target_audience", nullable = false, length = 300)
    private String targetAudience;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "creator_profile_content_pillars",
            joinColumns = @JoinColumn(name = "profile_id")
    )
    @OrderColumn(name = "pillar_order")
    @Column(name = "pillar", nullable = false, length = 100)
    private List<String> contentPillars = new ArrayList<>();

    @Column(name = "brand_voice", nullable = false, length = 500)
    private String brandVoice;

    @Column(name = "brand_preferences", length = 1000)
    private String brandPreferences;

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

