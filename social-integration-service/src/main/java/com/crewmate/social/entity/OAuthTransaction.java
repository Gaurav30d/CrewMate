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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Short-lived, single-use pending OAuth 2.0 authorization transaction bound to a CrewMate user.
 * Stores only the SHA-256 hash of OAuth state and the AES-256-GCM encrypted PKCE verifier.
 */
@Entity
@Table(
        name = "oauth_transactions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_oauth_transactions_state_hash", columnNames = "state_hash")
        },
        indexes = {
                @Index(name = "idx_oauth_transactions_user_platform", columnList = "user_id, platform"),
                @Index(name = "idx_oauth_transactions_expires_at", columnList = "expires_at")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class OAuthTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false, updatable = false, length = 32)
    private SocialPlatform platform;

    @Column(name = "state_hash", nullable = false, updatable = false, length = 64)
    private String stateHash;

    @Column(name = "encrypted_code_verifier", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String encryptedCodeVerifier;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    public boolean isConsumed() {
        return this.consumedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !this.expiresAt.isAfter(now);
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }
}
