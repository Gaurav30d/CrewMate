package com.crewmate.userbrand.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import java.util.Locale;
import java.util.UUID;

/**
 * An individual inferred or creator-managed attribute belonging to a {@link BrandBrain}.
 */
@Entity
@Table(
        name = "brand_brain_attributes",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_brand_brain_attr_unique_key",
                        columnNames = {"brand_brain_id", "attribute_type", "normalized_label"}
                )
        },
        indexes = {
                @Index(name = "idx_brand_brain_attr_brain_status", columnList = "brand_brain_id, review_status"),
                @Index(name = "idx_brand_brain_attr_brain_type", columnList = "brand_brain_id, attribute_type")
        }
)
public class BrandBrainAttribute {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "brand_brain_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_brand_brain_attributes_brain")
    )
    private BrandBrain brandBrain;

    @Enumerated(EnumType.STRING)
    @Column(name = "attribute_type", nullable = false, length = 32)
    private BrandBrainAttributeType attributeType;

    @Column(name = "label", nullable = false, length = 200)
    private String label;

    @Column(name = "normalized_label", nullable = false, length = 200)
    private String normalizedLabel;

    @Column(name = "description", length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "confidence", nullable = false, length = 16)
    private BrandBrainConfidence confidence;

    @Column(name = "hypothesis", nullable = false)
    private boolean hypothesis;

    @Column(name = "evidence_summary", length = 500)
    private String evidenceSummary;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 32)
    private BrandBrainSource source;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 32)
    private BrandBrainReviewStatus reviewStatus;

    @Column(name = "source_fingerprint", length = 64)
    private String sourceFingerprint;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public BrandBrainAttribute() {
    }

    /**
     * Normalizes an attribute label for case- and whitespace-insensitive deduplication.
     */
    public static String normalizeLabel(String rawLabel) {
        if (rawLabel == null) {
            return "";
        }
        return rawLabel.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Cleans display spacing on a label while preserving creator/AI casing.
     */
    public static String cleanDisplayLabel(String rawLabel) {
        if (rawLabel == null) {
            return null;
        }
        return rawLabel.trim().replaceAll("\\s+", " ");
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        syncNormalizedLabel();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
        syncNormalizedLabel();
    }

    private void syncNormalizedLabel() {
        if (this.label != null) {
            this.label = cleanDisplayLabel(this.label);
            this.normalizedLabel = normalizeLabel(this.label);
        }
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

    public BrandBrainAttributeType getAttributeType() {
        return attributeType;
    }

    public void setAttributeType(BrandBrainAttributeType attributeType) {
        this.attributeType = attributeType;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = cleanDisplayLabel(label);
        this.normalizedLabel = normalizeLabel(this.label);
    }

    public String getNormalizedLabel() {
        return normalizedLabel;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BrandBrainConfidence getConfidence() {
        return confidence;
    }

    public void setConfidence(BrandBrainConfidence confidence) {
        this.confidence = confidence;
    }

    public boolean isHypothesis() {
        return hypothesis;
    }

    public void setHypothesis(boolean hypothesis) {
        this.hypothesis = hypothesis;
    }

    public String getEvidenceSummary() {
        return evidenceSummary;
    }

    public void setEvidenceSummary(String evidenceSummary) {
        this.evidenceSummary = evidenceSummary;
    }

    public BrandBrainSource getSource() {
        return source;
    }

    public void setSource(BrandBrainSource source) {
        this.source = source;
    }

    public BrandBrainReviewStatus getReviewStatus() {
        return reviewStatus;
    }

    public void setReviewStatus(BrandBrainReviewStatus reviewStatus) {
        this.reviewStatus = reviewStatus;
    }

    public String getSourceFingerprint() {
        return sourceFingerprint;
    }

    public void setSourceFingerprint(String sourceFingerprint) {
        this.sourceFingerprint = sourceFingerprint;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
