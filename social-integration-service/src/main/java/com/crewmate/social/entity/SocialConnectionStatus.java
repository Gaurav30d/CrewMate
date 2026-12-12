package com.crewmate.social.entity;

/**
 * Lifecycle state of an external social account connection.
 */
public enum SocialConnectionStatus {
    ACTIVE,
    NEEDS_REAUTH,
    REVOKED,
    DISCONNECTED
}
