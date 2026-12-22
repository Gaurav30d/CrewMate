package com.crewmate.userbrand.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks an external video analyzed to produce or refresh a {@link BrandBrain}.
 */
@Entity
@Table(
        name = "brand_brain_analyzed_videos",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_brand_brain_video_unique",
                        columnNames = {"brand_brain_id", "external_video_id"}
                )
        },
        indexes = {
                @Index(name = "idx_brand_brain_videos_brain", columnList = "brand_brain_id, analyzed_at")
        }
)
public class BrandBrainAnalyzedVideo {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "brand_brain_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_brand_brain_videos_brain")
    )
    private BrandBrain brandBrain;

    @Column(name = "external_video_id", nullable = false, length = 128)
    private String externalVideoId;

    @Column(name = "video_title", nullable = false, length = 300)
    private String videoTitle;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "analyzed_at", nullable = false)
    private Instant analyzedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public BrandBrainAnalyzedVideo() {
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public BrandBrain getBrandBrain() {
        return brandBrain;
    }

    public void setBrandBrain(BrandBrain brandBrain) {
        this.brandBrain = brandBrain;
    }

    public String getExternalVideoId() {
        return externalVideoId;
    }

    public void setExternalVideoId(String externalVideoId) {
        this.externalVideoId = externalVideoId;
    }

    public String getVideoTitle() {
        return videoTitle;
    }

    public void setVideoTitle(String videoTitle) {
        this.videoTitle = videoTitle;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(Instant analyzedAt) {
        this.analyzedAt = analyzedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
