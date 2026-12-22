package com.crewmate.userbrand.repository;

import com.crewmate.userbrand.entity.BrandBrainAttribute;
import com.crewmate.userbrand.entity.BrandBrainReviewStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence operations for {@link BrandBrainAttribute}.
 */
public interface BrandBrainAttributeRepository extends JpaRepository<BrandBrainAttribute, UUID> {

    List<BrandBrainAttribute> findByBrandBrainIdOrderByCreatedAtAsc(UUID brandBrainId);

    List<BrandBrainAttribute> findByBrandBrainIdAndReviewStatusOrderByCreatedAtAsc(
            UUID brandBrainId,
            BrandBrainReviewStatus reviewStatus
    );

    Optional<BrandBrainAttribute> findByIdAndBrandBrainUserId(UUID id, UUID userId);
}
