package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidIdeationRequestException;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.CreatorProfileContextDto;
import com.crewmate.aigen.dto.GenerateIdeasRequest;
import com.crewmate.aigen.dto.GenerateIdeasResponse;
import com.crewmate.aigen.dto.GeneratedIdeasPayload;
import com.crewmate.aigen.dto.IdeaVaultItemDto;
import com.crewmate.aigen.dto.IdeationContextSummary;
import com.crewmate.aigen.dto.PagedIdeaVaultDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto;
import com.crewmate.aigen.dto.PersistedBrandBrainDto.AnalyzedVideoDto;
import com.crewmate.aigen.dto.SocialAccountDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Orchestrates personalized AI content ideation across creator profile, Brand Brain context,
 * existing Idea Vault records, optional live YouTube uploads, and creator instructions without
 * persisting any generated ideas automatically.
 */
@Service
public class IdeaGenerationService {

    static final String YOUTUBE_PLATFORM = "YOUTUBE";
    static final String ACTIVE_STATUS = "ACTIVE";
    static final String YOUTUBE_READONLY_SCOPE = "https://www.googleapis.com/auth/youtube.readonly";
    static final String YOUTUBE_ANALYTICS_SCOPE = "https://www.googleapis.com/auth/yt-analytics.readonly";
    static final int UPSTREAM_PAGE_SIZE = 10;
    static final int MAX_PAGES = 2;
    static final int MAX_YOUTUBE_VIDEOS = 20;
    static final long DEFAULT_REPORTING_WINDOW_DAYS = 28L;

    private static final String SAFE_PROVIDER_ERROR =
            "Failed to generate content ideas. Please try again later.";
    private static final String NO_PROFILE_LIMITATION =
            "Creator Profile is not yet configured; ideas do not reflect saved profile preferences.";
    private static final String NO_BRAND_BRAIN_LIMITATION =
            "No Brand Brain analysis or attributes exist yet; ideas are grounded without Brand Brain attributes.";
    private static final String NO_LIVE_YOUTUBE_LIMITATION =
            "No live YouTube account was supplied for this run; fresh published uploads were not fetched.";
    private static final String EMPTY_IDEA_VAULT_LIMITATION =
            "Existing Idea Vault is empty; duplicate prevention against saved ideas was skipped.";

    private static final Logger log = LoggerFactory.getLogger(IdeaGenerationService.class);

    private final UserBrandClient userBrandClient;
    private final ContentIdeaClient contentIdeaClient;
    private final SocialAnalyticsClient socialAnalyticsClient;
    private final IdeaPromptBuilder promptBuilder;
    private final IdeaGenerationValidator ideaValidator;
    private final ChatClient chatClient;
    private final Clock clock;

    public IdeaGenerationService(
            UserBrandClient userBrandClient,
            ContentIdeaClient contentIdeaClient,
            SocialAnalyticsClient socialAnalyticsClient,
            IdeaPromptBuilder promptBuilder,
            IdeaGenerationValidator ideaValidator,
            ChatClient chatClient,
            Clock clock
    ) {
        this.userBrandClient = userBrandClient;
        this.contentIdeaClient = contentIdeaClient;
        this.socialAnalyticsClient = socialAnalyticsClient;
        this.promptBuilder = promptBuilder;
        this.ideaValidator = ideaValidator;
        this.chatClient = chatClient;
        this.clock = clock;
    }

    /**
     * Generates validated, personalized content ideas for the authenticated creator.
     * Never writes to Content Service or User &amp; Brand Service.
     */
    public GenerateIdeasResponse generateIdeas(
            UUID userId,
            GenerateIdeasRequest request,
            String bearerToken
    ) {
        if (userId == null || bearerToken == null || bearerToken.isBlank()) {
            throw new AiGenerationException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required or the token is invalid"
            );
        }
        validateRequest(request);

        BrandBrainContextDto brandBrainContext = userBrandClient.fetchBrandBrainContext(bearerToken);
        List<AnalyzedVideoDto> previouslyAnalyzedVideos = fetchHistoricalAnalyzedVideos(brandBrainContext, bearerToken);

        PagedIdeaVaultDto ideaVaultPage = contentIdeaClient.fetchRecentIdeas(bearerToken);
        List<IdeaVaultItemDto> existingIdeas = safeNonNullList(ideaVaultPage != null ? ideaVaultPage.content() : null);

        boolean usedLiveYouTube = request.accountId() != null;
        List<YouTubeVideoAnalyticsItemDto> freshPublishedVideos = usedLiveYouTube
                ? fetchFreshYouTubeVideos(request.accountId(), Boolean.TRUE.equals(request.includeUnlisted()), bearerToken)
                : List.of();

        ensureSufficientContext(brandBrainContext, previouslyAnalyzedVideos, freshPublishedVideos, existingIdeas, request);

        GeneratedIdeasPayload rawPayload = invokeGemini(
                userId,
                request.accountId(),
                brandBrainContext,
                previouslyAnalyzedVideos,
                freshPublishedVideos,
                existingIdeas,
                request
        );

        IdeaGenerationValidator.ValidatedIdeationResult validated = ideaValidator.validate(
                rawPayload,
                request.ideaCount(),
                brandBrainContext,
                previouslyAnalyzedVideos,
                freshPublishedVideos,
                existingIdeas
        );

        IdeationContextSummary summary = buildContextSummary(
                brandBrainContext,
                previouslyAnalyzedVideos,
                freshPublishedVideos,
                existingIdeas,
                request,
                usedLiveYouTube
        );

        List<String> limitations = buildLimitations(
                validated.limitations(),
                brandBrainContext,
                existingIdeas,
                usedLiveYouTube
        );

        log.info(
                "Completed AI ideation userId={} ideaCount={} usedLiveYouTubeAccount={} existingIdeasCount={}",
                userId,
                validated.ideas().size(),
                usedLiveYouTube,
                existingIdeas.size()
        );

        return new GenerateIdeasResponse(
                validated.ideas().size(),
                request.language(),
                validated.ideas(),
                summary,
                limitations
        );
    }

    private void validateRequest(GenerateIdeasRequest request) {
        if (request == null) {
            throw new InvalidIdeationRequestException("Ideation request is required");
        }
        int ideaCount = request.ideaCount() != null ? request.ideaCount() : GenerateIdeasRequest.DEFAULT_IDEA_COUNT;
        if (ideaCount < GenerateIdeasRequest.MIN_IDEA_COUNT || ideaCount > GenerateIdeasRequest.MAX_IDEA_COUNT) {
            throw new InvalidIdeationRequestException("ideaCount must be between 1 and 10");
        }
        if (!request.isIncludeUnlistedValidForAccount()) {
            throw new InvalidIdeationRequestException("includeUnlisted requires accountId");
        }
    }

    private List<AnalyzedVideoDto> fetchHistoricalAnalyzedVideos(
            BrandBrainContextDto brandBrainContext,
            String bearerToken
    ) {
        if (brandBrainContext == null
                || !brandBrainContext.hasBrandBrain()
                || brandBrainContext.analyzedVideoIds() == null
                || brandBrainContext.analyzedVideoIds().isEmpty()) {
            return List.of();
        }
        PersistedBrandBrainDto persisted = userBrandClient.fetchBrandBrain(bearerToken);
        return safeNonNullList(persisted != null ? persisted.analyzedVideos() : null);
    }

    private List<YouTubeVideoAnalyticsItemDto> fetchFreshYouTubeVideos(
            UUID accountId,
            boolean includeUnlisted,
            String bearerToken
    ) {
        SocialAccountDto account = socialAnalyticsClient.fetchAccount(accountId, bearerToken);
        verifyYouTubeAccount(account);

        LocalDate endDate = MonthlyComparisonDateResolver.resolveLatestAvailableDate(clock);
        LocalDate startDate = endDate.minusDays(DEFAULT_REPORTING_WINDOW_DAYS - 1);

        List<YouTubeVideoAnalyticsItemDto> eligible = new ArrayList<>(MAX_YOUTUBE_VIDEOS);
        Set<String> seenVideoIds = new LinkedHashSet<>();

        String pageToken = null;
        for (int pageNumber = 1; pageNumber <= MAX_PAGES; pageNumber++) {
            YouTubeVideoAnalyticsPageDto page = socialAnalyticsClient.fetchVideoAnalytics(
                    accountId,
                    startDate,
                    endDate,
                    pageToken,
                    UPSTREAM_PAGE_SIZE,
                    bearerToken
            );
            collectEligibleVideos(page, includeUnlisted, seenVideoIds, eligible);

            String nextPageToken = page != null ? trimToNull(page.nextPageToken()) : null;
            if (eligible.size() >= MAX_YOUTUBE_VIDEOS || nextPageToken == null) {
                break;
            }
            pageToken = nextPageToken;
        }

        return List.copyOf(eligible);
    }

    private void verifyYouTubeAccount(SocialAccountDto account) {
        if (account == null) {
            throw new AiGenerationException(
                    HttpStatus.BAD_GATEWAY,
                    "Failed to retrieve YouTube account details. Please try again later."
            );
        }
        if (!YOUTUBE_PLATFORM.equalsIgnoreCase(trimToNull(account.platform()))) {
            throw new InvalidIdeationRequestException("Live YouTube ideation context supports YouTube accounts only");
        }
        if (!ACTIVE_STATUS.equalsIgnoreCase(trimToNull(account.connectionStatus()))) {
            throw new AiGenerationException(
                    HttpStatus.CONFLICT,
                    "Connected YouTube account is not active. Please reconnect your account."
            );
        }

        Set<String> grantedScopes = account.grantedScopes() == null
                ? Set.of()
                : account.grantedScopes().stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(scope -> !scope.isEmpty())
                        .collect(Collectors.toSet());

        if (!grantedScopes.contains(YOUTUBE_READONLY_SCOPE) || !grantedScopes.contains(YOUTUBE_ANALYTICS_SCOPE)) {
            throw new AiGenerationException(
                    HttpStatus.FORBIDDEN,
                    "Connected YouTube account does not have the required YouTube permissions"
            );
        }
    }

    private void collectEligibleVideos(
            YouTubeVideoAnalyticsPageDto page,
            boolean includeUnlisted,
            Set<String> seenVideoIds,
            List<YouTubeVideoAnalyticsItemDto> eligible
    ) {
        if (page == null || page.items() == null || eligible.size() >= MAX_YOUTUBE_VIDEOS) {
            return;
        }
        for (YouTubeVideoAnalyticsItemDto item : page.items()) {
            if (eligible.size() >= MAX_YOUTUBE_VIDEOS) {
                break;
            }
            if (item == null) {
                continue;
            }
            String trimmedVideoId = trimToNull(item.videoId());
            if (trimmedVideoId == null) {
                continue;
            }

            String title = trimToNull(item.title());
            String privacyStatus = trimToNull(item.privacyStatus());
            if (title == null && item.publishedAt() == null && privacyStatus == null) {
                continue;
            }
            if (!isEligiblePrivacyStatus(privacyStatus, includeUnlisted)) {
                continue;
            }
            if (!seenVideoIds.add(trimmedVideoId)) {
                continue;
            }

            eligible.add(normalizeVideoItem(item, trimmedVideoId));
        }
    }

    private boolean isEligiblePrivacyStatus(String privacyStatus, boolean includeUnlisted) {
        if (privacyStatus == null) {
            return false;
        }
        if ("public".equalsIgnoreCase(privacyStatus)) {
            return true;
        }
        return includeUnlisted && "unlisted".equalsIgnoreCase(privacyStatus);
    }

    private YouTubeVideoAnalyticsItemDto normalizeVideoItem(YouTubeVideoAnalyticsItemDto item, String trimmedVideoId) {
        if (trimmedVideoId.equals(item.videoId())) {
            return item;
        }
        return new YouTubeVideoAnalyticsItemDto(
                trimmedVideoId,
                item.title(),
                item.description(),
                item.thumbnailUrl(),
                item.publishedAt(),
                item.durationSeconds(),
                item.privacyStatus(),
                item.analytics()
        );
    }

    private void ensureSufficientContext(
            BrandBrainContextDto brandBrainContext,
            List<AnalyzedVideoDto> previouslyAnalyzedVideos,
            List<YouTubeVideoAnalyticsItemDto> freshPublishedVideos,
            List<IdeaVaultItemDto> existingIdeas,
            GenerateIdeasRequest request
    ) {
        boolean hasCreatorProfile = hasMeaningfulProfile(
                brandBrainContext != null ? brandBrainContext.creatorProfile() : null
        );
        boolean hasActiveAttributes = brandBrainContext != null
                && brandBrainContext.activeAttributes() != null
                && !brandBrainContext.activeAttributes().isEmpty();
        boolean hasRejectedAttributes = brandBrainContext != null
                && brandBrainContext.excludedAttributes() != null
                && !brandBrainContext.excludedAttributes().isEmpty();
        boolean hasSummary = brandBrainContext != null && trimToNull(brandBrainContext.analysisSummary()) != null;
        boolean hasBrandBrainContext = hasActiveAttributes || hasRejectedAttributes || hasSummary;
        boolean hasHistoricalVideos = !previouslyAnalyzedVideos.isEmpty();
        boolean hasFreshVideos = !freshPublishedVideos.isEmpty();
        boolean hasExistingIdeas = !existingIdeas.isEmpty();
        boolean hasInstructions = trimToNull(request.instructions()) != null;

        if (!hasCreatorProfile
                && !hasBrandBrainContext
                && !hasHistoricalVideos
                && !hasFreshVideos
                && !hasExistingIdeas
                && !hasInstructions) {
            throw new InvalidIdeationRequestException(
                    "Provide creator instructions or set up your Creator Profile, Brand Brain, or Idea Vault before generating ideas."
            );
        }
    }

    private GeneratedIdeasPayload invokeGemini(
            UUID userId,
            UUID accountId,
            BrandBrainContextDto brandBrainContext,
            List<AnalyzedVideoDto> previouslyAnalyzedVideos,
            List<YouTubeVideoAnalyticsItemDto> freshPublishedVideos,
            List<IdeaVaultItemDto> existingIdeas,
            GenerateIdeasRequest request
    ) {
        String systemPrompt = promptBuilder.buildSystemPrompt();
        String userPrompt = promptBuilder.buildUserPrompt(
                brandBrainContext,
                previouslyAnalyzedVideos,
                freshPublishedVideos,
                existingIdeas,
                request
        );
        try {
            return chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .entity(GeneratedIdeasPayload.class);
        } catch (RuntimeException ex) {
            log.warn("AI ideation provider call failed userId={} accountId={} exceptionType={}",
                    userId, accountId, ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR, ex);
        }
    }

    private IdeationContextSummary buildContextSummary(
            BrandBrainContextDto brandBrainContext,
            List<AnalyzedVideoDto> previouslyAnalyzedVideos,
            List<YouTubeVideoAnalyticsItemDto> freshPublishedVideos,
            List<IdeaVaultItemDto> existingIdeas,
            GenerateIdeasRequest request,
            boolean usedLiveYouTube
    ) {
        boolean hasCreatorProfile = hasMeaningfulProfile(
                brandBrainContext != null ? brandBrainContext.creatorProfile() : null
        );
        int activeCount = brandBrainContext != null && brandBrainContext.activeAttributes() != null
                ? brandBrainContext.activeAttributes().size()
                : 0;
        int rejectedCount = brandBrainContext != null && brandBrainContext.excludedAttributes() != null
                ? brandBrainContext.excludedAttributes().size()
                : 0;

        Set<String> distinctVideoIds = new LinkedHashSet<>();
        for (YouTubeVideoAnalyticsItemDto video : freshPublishedVideos) {
            String id = trimToNull(video.videoId());
            if (id != null) {
                distinctVideoIds.add(id);
            }
        }
        for (AnalyzedVideoDto video : previouslyAnalyzedVideos) {
            String id = trimToNull(video.externalVideoId());
            if (id != null) {
                distinctVideoIds.add(id);
            }
        }

        return new IdeationContextSummary(
                hasCreatorProfile,
                activeCount,
                rejectedCount,
                distinctVideoIds.size(),
                existingIdeas.size(),
                trimToNull(request.instructions()) != null,
                usedLiveYouTube
        );
    }

    private List<String> buildLimitations(
            List<String> validatedLimitations,
            BrandBrainContextDto brandBrainContext,
            List<IdeaVaultItemDto> existingIdeas,
            boolean usedLiveYouTube
    ) {
        Set<String> merged = new LinkedHashSet<>(validatedLimitations);
        if (brandBrainContext == null || !hasMeaningfulProfile(brandBrainContext.creatorProfile())) {
            merged.add(NO_PROFILE_LIMITATION);
        }
        if (brandBrainContext == null || !brandBrainContext.hasBrandBrain()) {
            merged.add(NO_BRAND_BRAIN_LIMITATION);
        }
        if (!usedLiveYouTube) {
            merged.add(NO_LIVE_YOUTUBE_LIMITATION);
        }
        if (existingIdeas.isEmpty()) {
            merged.add(EMPTY_IDEA_VAULT_LIMITATION);
        }
        return List.copyOf(merged);
    }

    private boolean hasMeaningfulProfile(CreatorProfileContextDto profile) {
        if (profile == null) {
            return false;
        }
        if (trimToNull(profile.bio()) != null
                || trimToNull(profile.niche()) != null
                || trimToNull(profile.language()) != null
                || trimToNull(profile.targetAudience()) != null
                || trimToNull(profile.brandVoice()) != null
                || trimToNull(profile.brandPreferences()) != null) {
            return true;
        }
        return profile.contentPillars() != null
                && profile.contentPillars().stream().anyMatch(pillar -> trimToNull(pillar) != null);
    }

    private static <T> List<T> safeNonNullList(List<T> rawList) {
        if (rawList == null || rawList.isEmpty()) {
            return List.of();
        }
        return rawList.stream().filter(Objects::nonNull).toList();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
