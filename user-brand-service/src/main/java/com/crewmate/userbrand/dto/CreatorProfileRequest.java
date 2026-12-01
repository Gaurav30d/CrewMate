package com.crewmate.userbrand.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Request payload for creating or updating the authenticated user's creator
 * profile.
 */
public record CreatorProfileRequest(
                @Size(max = 1000, message = "Bio must not exceed 1000 characters") String bio,

                @NotBlank(message = "Niche must not be blank") @Size(max = 150, message = "Niche must not exceed 150 characters") String niche,

                @NotBlank(message = "Language must not be blank") @Size(max = 50, message = "Language must not exceed 50 characters") String language,

                @NotBlank(message = "Target audience must not be blank") @Size(max = 300, message = "Target audience must not exceed 300 characters") String targetAudience,

                @NotEmpty(message = "At least one content pillar is required") @Size(max = 10, message = "At most 10 content pillars are allowed") List<@NotBlank(message = "Content pillar must not be blank") @Size(max = 100, message = "Content pillar must not exceed 100 characters") String> contentPillars,

                @NotBlank(message = "Brand voice must not be blank") @Size(max = 500, message = "Brand voice must not exceed 500 characters") String brandVoice,

                @Size(max = 1000, message = "Brand preferences must not exceed 1000 characters") String brandPreferences) {
        public CreatorProfileRequest {
                bio = bio != null ? bio.trim() : null;
                niche = niche != null ? niche.trim() : null;
                language = language != null ? language.trim() : null;
                targetAudience = targetAudience != null ? targetAudience.trim() : null;
                contentPillars = contentPillars != null
                                ? contentPillars.stream()
                                                .map(pillar -> pillar != null ? pillar.trim() : null)
                                                .collect(Collectors.toList())
                                : null;
                brandVoice = brandVoice != null ? brandVoice.trim() : null;
                brandPreferences = brandPreferences != null ? brandPreferences.trim() : null;
        }
}
