package com.crewmate.social.repository;

import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link SocialAccount} records scoped to the owning CrewMate user.
 */
public interface SocialAccountRepository extends JpaRepository<SocialAccount, UUID> {

    List<SocialAccount> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    List<SocialAccount> findAllByUserIdAndPlatformOrderByCreatedAtDesc(UUID userId, SocialPlatform platform);

    List<SocialAccount> findAllByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, SocialConnectionStatus status);

    Optional<SocialAccount> findByIdAndUserId(UUID id, UUID userId);

    Optional<SocialAccount> findByUserIdAndPlatformAndExternalAccountId(
            UUID userId,
            SocialPlatform platform,
            String externalAccountId
    );

    boolean existsByUserIdAndPlatformAndExternalAccountId(
            UUID userId,
            SocialPlatform platform,
            String externalAccountId
    );

    long deleteByIdAndUserId(UUID id, UUID userId);
}
