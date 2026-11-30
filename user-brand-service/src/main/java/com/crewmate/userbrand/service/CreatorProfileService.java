package com.crewmate.userbrand.service;

import com.crewmate.userbrand.common.exception.ResourceNotFoundException;
import com.crewmate.userbrand.dto.CreatorProfileRequest;
import com.crewmate.userbrand.dto.CreatorProfileResponse;
import com.crewmate.userbrand.entity.CreatorProfile;
import com.crewmate.userbrand.repository.CreatorProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages creator and brand profiles scoped strictly to the authenticated user.
 */
@Service
public class CreatorProfileService {

    private final CreatorProfileRepository creatorProfileRepository;

    public CreatorProfileService(CreatorProfileRepository creatorProfileRepository) {
        this.creatorProfileRepository = creatorProfileRepository;
    }

    /**
     * Creates a new profile or updates the existing profile for the authenticated user.
     */
    @Transactional
    public UpsertResult upsertProfile(UUID userId, CreatorProfileRequest request) {
        Optional<CreatorProfile> existingProfile = creatorProfileRepository.findByUserId(userId);
        boolean created = existingProfile.isEmpty();

        CreatorProfile profile = existingProfile.orElseGet(() -> {
            CreatorProfile newProfile = new CreatorProfile();
            newProfile.setUserId(userId);
            return newProfile;
        });

        profile.setBio(request.bio());
        profile.setNiche(request.niche());
        profile.setLanguage(request.language());
        profile.setTargetAudience(request.targetAudience());
        profile.getContentPillars().clear();
        profile.getContentPillars().addAll(request.contentPillars());
        profile.setBrandVoice(request.brandVoice());
        profile.setBrandPreferences(request.brandPreferences());

        CreatorProfile saved = creatorProfileRepository.saveAndFlush(profile);
        return new UpsertResult(created, toResponse(saved));
    }

    /**
     * Retrieves the authenticated user's profile.
     */
    @Transactional(readOnly = true)
    public CreatorProfileResponse getProfile(UUID userId) {
        CreatorProfile profile = creatorProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Creator profile not found"));
        return toResponse(profile);
    }

    private CreatorProfileResponse toResponse(CreatorProfile profile) {
        return new CreatorProfileResponse(
                profile.getId(),
                profile.getUserId(),
                profile.getBio(),
                profile.getNiche(),
                profile.getLanguage(),
                profile.getTargetAudience(),
                List.copyOf(profile.getContentPillars()),
                profile.getBrandVoice(),
                profile.getBrandPreferences(),
                profile.getCreatedAt(),
                profile.getUpdatedAt()
        );
    }

    public record UpsertResult(boolean created, CreatorProfileResponse profile) {
    }
}

