package com.crewmate.userbrand.repository;

import com.crewmate.userbrand.entity.BrandBrainAnalyzedVideo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Persistence operations for {@link BrandBrainAnalyzedVideo}.
 */
public interface BrandBrainAnalyzedVideoRepository extends JpaRepository<BrandBrainAnalyzedVideo, UUID> {

    List<BrandBrainAnalyzedVideo> findByBrandBrainIdOrderByAnalyzedAtDesc(UUID brandBrainId);
}
