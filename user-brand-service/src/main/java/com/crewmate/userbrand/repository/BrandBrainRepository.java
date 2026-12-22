package com.crewmate.userbrand.repository;

import com.crewmate.userbrand.entity.BrandBrain;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence operations for {@link BrandBrain}.
 */
public interface BrandBrainRepository extends JpaRepository<BrandBrain, UUID> {

    Optional<BrandBrain> findByUserId(UUID userId);
}
