package com.crewmate.social.entity;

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
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Persistent connection between a CrewMate user and an external social media account.
 * Stores encrypted OAuth tokens and connection metadata scoped to the owning user.
 */
@Entity
@Table(
        name = "social_accounts",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_social_accounts_user_platform_external_id",
                        columnNames = {"user_id", "platform", "external_account_id"}
                )
        },
        indexes = {
                @Index(name = "idx_social_accounts_user_id", columnList = "user_id"),
                @Index(name = "idx_social_accounts_platform", columnList = "platform"),
                @Index(name = "idx_social_accounts_user_platform", columnList = "user_id, platform"),
                @Index(name = "idx_social_accounts_user_status", columnList = "user_id, status")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class SocialAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false, updatable = false, length = 32)
    private SocialPlatform platform;

    @Column(name = "external_account_id", nullable = false, length = 128)
    private String externalAccountId;

    @Column(name = "external_account_name", nullable = false, length = 255)
    private String externalAccountName;

    @Column(name = "external_account_url", length = 500)
    private String externalAccountUrl;

    @Column(name = "encrypted_access_token", nullable = false, columnDefinition = "TEXT")
    private String encryptedAccessToken;

    @Column(name = "encrypted_refresh_token", columnDefinition = "TEXT")
    private String encryptedRefreshToken;

    @Column(name = "token_expires_at")
    private Instant tokenExpiresAt;

    @Column(name = "granted_scopes", nullable = false, length = 1000)
    private String grantedScopes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private SocialConnectionStatus status = SocialConnectionStatus.ACTIVE;

    @Column(name = "token_refresh_lock_id", length = 64)
    private String tokenRefreshLockId;

    @Column(name = "token_refresh_started_at")
    private Instant tokenRefreshStartedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.status == null) {
            this.status = SocialConnectionStatus.ACTIVE;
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
