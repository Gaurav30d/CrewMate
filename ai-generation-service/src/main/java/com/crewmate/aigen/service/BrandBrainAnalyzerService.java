package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidBrandBrainAnalysisRequestException;
import com.crewmate.aigen.dto.AnalyzeBrandBrainRequest;
import com.crewmate.aigen.dto.AnalyzeBrandBrainResponse;
import com.crewmate.aigen.dto.BrandBrainAttributeDto;
import com.crewmate.aigen.dto.BrandBrainAttributeType;
import com.crewmate.aigen.dto.BrandBrainContextDto;
import com.crewmate.aigen.dto.BrandBrainFindingDto;
import com.crewmate.aigen.dto.BrandBrainSource;
import com.crewmate.aigen.dto.GeneratedBrandBrainAnalysis;
import com.crewmate.aigen.dto.GeneratedBrandBrainAttribute;
import com.crewmate.aigen.dto.PersistedBrandBrainDto;
import com.crewmate.aigen.dto.SaveBrandBrainSnapshotDto;
import com.crewmate.aigen.dto.SnapshotAnalyzedVideoDto;
import com.crewmate.aigen.dto.SnapshotAttributeDto;
import com.crewmate.aigen.dto.SocialAccountDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Orchestrates YouTube channel Brand Brain discovery and snapshot persistence:
 * loads existing context, verifies YouTube account ownership and OAuth scopes,
 * fetches up to two pages of eligible videos, checks deterministic content fingerprints,
 * invokes Gemini once with untrusted-data isolation, validates structured findings,
 * and persists the snapshot through User &amp; Brand Service.
 */
@Service
public class BrandBrainAnalyzerService {

    static final String YOUTUBE_PLATFORM = "YOUTUBE";
    static final String ACTIVE_STATUS = "ACTIVE";
    static final String YOUTUBE_READONLY_SCOPE = "https://www.googleapis.com/auth/youtube.readonly";
    static final String YOUTUBE_ANALYTICS_SCOPE = "https://www.googleapis.com/auth/yt-analytics.readonly";
    static final int UPSTREAM_PAGE_SIZE = 10;
    static final int MAX_PAGES = 2;
    static final long DEFAULT_REPORTING_WINDOW_DAYS = 28L;

    static final String CACHED_NOOP_LIMITATION =
            "Analysis was skipped because YouTube content metadata and creator profile inputs match the existing analyzed snapshot.";

    private static final String SAFE_PROVIDER_ERROR =
            "Failed to generate Brand Brain analysis. Please try again later.";
    private static final String DEFAULT_VIDEO_TITLE = "Untitled";

    private static final Logger log = LoggerFactory.getLogger(BrandBrainAnalyzerService.class);

    private final UserBrandClient userBrandClient;
    private final SocialAnalyticsClient socialAnalyticsClient;
    private final BrandBrainFingerprintCalculator fingerprintCalculator;
    private final BrandBrainPromptBuilder promptBuilder;
    private final BrandBrainAnalysisValidator analysisValidator;
    private final ChatClient chatClient;
    private final Clock clock;

    public BrandBrainAnalyzerService(
            UserBrandClient userBrandClient,
            SocialAnalyticsClient socialAnalyticsClient,
            BrandBrainFingerprintCalculator fingerprintCalculator,
            BrandBrainPromptBuilder promptBuilder,
            BrandBrainAnalysisValidator analysisValidator,
            ChatClient chatClient,
            Clock clock
    ) {
        this.userBrandClient = userBrandClient;
        this.socialAnalyticsClient = socialAnalyticsClient;
        this.fingerprintCalculator = fingerprintCalculator;
        this.promptBuilder = promptBuilder;
        this.analysisValidator = analysisValidator;
        this.chatClient = chatClient;
        this.clock = clock;
    }

    /**
     * Runs Brand Brain analysis (or returns a cached no-op view if unchanged and not forced)
     * scoped strictly to the authenticated {@code userId}.
     */
    public AnalyzeBrandBrainResponse analyze(
            UUID userId,
            AnalyzeBrandBrainRequest request,
            String bearerToken
    ) {
        if (userId == null || bearerToken == null || bearerToken.isBlank()) {
            throw new AiGenerationException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required or the token is invalid"
            );
        }
        if (request == null || request.accountId() == null) {
            throw new InvalidBrandBrainAnalysisRequestException("Account ID is required");
        }

        int maxVideos = request.resolvedMaxVideos();
        if (maxVideos < AnalyzeBrandBrainRequest.MIN_VIDEOS || maxVideos > AnalyzeBrandBrainRequest.MAX_VIDEOS) {
            throw new InvalidBrandBrainAnalysisRequestException("maxVideos must be between 1 and 20");
        }
        boolean includeUnlisted = request.resolvedIncludeUnlisted();
        boolean forceRefresh = request.resolvedForceRefresh();

        BrandBrainContextDto context = userBrandClient.fetchBrandBrainContext(bearerToken);
        SocialAccountDto account = socialAnalyticsClient.fetchAccount(request.accountId(), bearerToken);
        verifyYouTubeAccount(account);

        EligibleVideoBatch videoBatch = fetchEligibleVideos(
                request.accountId(), maxVideos, includeUnlisted, bearerToken
        );
        List<YouTubeVideoAnalyticsItemDto> eligibleVideos = videoBatch.videos();
        if (eligibleVideos.isEmpty()) {
            throw new InvalidBrandBrainAnalysisRequestException(
                    "No eligible published YouTube videos were found to analyze"
            );
        }

        String channelName = trimToNull(account.externalAccountName());
        String fingerprint = fingerprintCalculator.computeChannelFingerprint(
                context.creatorProfile(),
                maxVideos,
                includeUnlisted,
                eligibleVideos
        );

        String existingFingerprint = trimToNull(context.sourceFingerprint());
        if (!forceRefresh && existingFingerprint != null && existingFingerprint.equalsIgnoreCase(fingerprint)) {
            return buildCachedNoOpResponse(userId, account, context, fingerprint, eligibleVideos.size(), bearerToken);
        }

        GeneratedBrandBrainAnalysis rawAnalysis = invokeGemini(
                request.accountId(), context, channelName, maxVideos, includeUnlisted, eligibleVideos
        );
        GeneratedBrandBrainAnalysis validated = analysisValidator.validate(rawAnalysis, videoBatch.trimmedVideoIds());

        Instant analyzedAt = Instant.now(clock);
        SaveBrandBrainSnapshotDto snapshot = buildSnapshot(
                request.accountId(),
                channelName,
                fingerprint,
                validated,
                eligibleVideos,
                analyzedAt
        );

        PersistedBrandBrainDto persisted = userBrandClient.saveAnalyzedSnapshot(userId, snapshot);
        log.info(
                "Completed Brand Brain analysis userId={} accountId={} videosAnalyzed={} attributesGenerated={}",
                userId,
                request.accountId(),
                eligibleVideos.size(),
                validated.attributes().size()
        );

        return new AnalyzeBrandBrainResponse(
                true,
                persisted.id(),
                request.accountId(),
                account.externalAccountId(),
                firstNonBlank(persisted.channelName(), channelName),
                eligibleVideos.size(),
                validated.attributes().size(),
                firstNonBlank(persisted.analysisSummary(), validated.analysisSummary()),
                firstNonBlank(persisted.sourceFingerprint(), fingerprint),
                persisted.lastAnalyzedAt() != null ? persisted.lastAnalyzedAt() : analyzedAt,
                groupFindingsByType(persisted),
                validated.limitations()
        );
    }

    private void verifyYouTubeAccount(SocialAccountDto account) {
        if (!YOUTUBE_PLATFORM.equalsIgnoreCase(trimToNull(account.platform()))) {
            throw new InvalidBrandBrainAnalysisRequestException("Brand Brain analysis supports YouTube accounts only");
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

    private EligibleVideoBatch fetchEligibleVideos(
            UUID accountId,
            int maxVideos,
            boolean includeUnlisted,
            String bearerToken
    ) {
        LocalDate endDate = MonthlyComparisonDateResolver.resolveLatestAvailableDate(clock);
        LocalDate startDate = endDate.minusDays(DEFAULT_REPORTING_WINDOW_DAYS - 1);

        List<YouTubeVideoAnalyticsItemDto> eligible = new ArrayList<>(maxVideos);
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
            collectEligibleFromPage(page, maxVideos, includeUnlisted, seenVideoIds, eligible);

            String nextPageToken = trimToNull(page.nextPageToken());
            if (eligible.size() >= maxVideos || nextPageToken == null) {
                break;
            }
            pageToken = nextPageToken;
        }

        return new EligibleVideoBatch(List.copyOf(eligible), Collections.unmodifiableSet(seenVideoIds));
    }

    private void collectEligibleFromPage(
            YouTubeVideoAnalyticsPageDto page,
            int maxVideos,
            boolean includeUnlisted,
            Set<String> seenVideoIds,
            List<YouTubeVideoAnalyticsItemDto> eligible
    ) {
        if (page == null || page.items() == null || eligible.size() >= maxVideos) {
            return;
        }
        for (YouTubeVideoAnalyticsItemDto item : page.items()) {
            if (eligible.size() >= maxVideos) {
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

            // Exclude deleted/unavailable stubs emitted by Social Integration Service.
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

    private AnalyzeBrandBrainResponse buildCachedNoOpResponse(
            UUID userId,
            SocialAccountDto account,
            BrandBrainContextDto context,
            String fingerprint,
            int currentRunVideosCount,
            String bearerToken
    ) {
        PersistedBrandBrainDto persisted = userBrandClient.fetchBrandBrain(bearerToken);
        log.info("Skipped Brand Brain analysis due to unchanged fingerprint userId={} accountId={} videosAnalyzed={}",
                userId, account.accountId(), currentRunVideosCount);

        UUID brandBrainId = persisted.id() != null ? persisted.id() : context.brandBrainId();
        String channelName = firstNonBlank(persisted.channelName(), account.externalAccountName(), context.channelName());
        String summary = firstNonBlank(persisted.analysisSummary(), context.analysisSummary());
        String resolvedFingerprint = firstNonBlank(persisted.sourceFingerprint(), fingerprint);
        Instant lastAnalyzedAt = persisted.lastAnalyzedAt() != null
                ? persisted.lastAnalyzedAt()
                : context.lastAnalyzedAt();

        return new AnalyzeBrandBrainResponse(
                false,
                brandBrainId,
                account.accountId(),
                account.externalAccountId(),
                channelName,
                currentRunVideosCount,
                0,
                summary,
                resolvedFingerprint,
                lastAnalyzedAt,
                groupFindingsByType(persisted),
                List.of(CACHED_NOOP_LIMITATION, BrandBrainAnalysisValidator.DEFAULT_METADATA_LIMITATION)
        );
    }

    private GeneratedBrandBrainAnalysis invokeGemini(
            UUID accountId,
            BrandBrainContextDto context,
            String channelName,
            int maxVideos,
            boolean includeUnlisted,
            List<YouTubeVideoAnalyticsItemDto> eligibleVideos
    ) {
        String systemPrompt = promptBuilder.buildSystemPrompt();
        String userPrompt = promptBuilder.buildUserPrompt(
                context,
                channelName,
                maxVideos,
                includeUnlisted,
                eligibleVideos
        );
        try {
            return chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .entity(GeneratedBrandBrainAnalysis.class);
        } catch (RuntimeException ex) {
            log.warn("Brand Brain analysis provider call failed accountId={} exceptionType={}",
                    accountId, ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR, ex);
        }
    }

    private SaveBrandBrainSnapshotDto buildSnapshot(
            UUID accountId,
            String channelName,
            String fingerprint,
            GeneratedBrandBrainAnalysis validated,
            List<YouTubeVideoAnalyticsItemDto> eligibleVideos,
            Instant analyzedAt
    ) {
        List<SnapshotAttributeDto> snapshotAttributes = validated.attributes().stream()
                .map(attr -> new SnapshotAttributeDto(
                        attr.type(),
                        attr.label(),
                        attr.description(),
                        attr.confidence(),
                        attr.hypothesis(),
                        attr.evidenceSummary(),
                        BrandBrainSource.YOUTUBE_CONTENT_ANALYSIS
                ))
                .toList();

        List<SnapshotAnalyzedVideoDto> snapshotVideos = eligibleVideos.stream()
                .map(video -> new SnapshotAnalyzedVideoDto(
                        video.videoId(),
                        firstNonBlank(video.title(), DEFAULT_VIDEO_TITLE),
                        video.publishedAt(),
                        fingerprintCalculator.computeVideoContentHash(video),
                        analyzedAt
                ))
                .toList();

        return new SaveBrandBrainSnapshotDto(
                accountId,
                channelName,
                fingerprint,
                validated.analysisSummary(),
                analyzedAt,
                snapshotAttributes,
                snapshotVideos
        );
    }

    private Map<BrandBrainAttributeType, List<BrandBrainFindingDto>> groupFindingsByType(
            PersistedBrandBrainDto persisted
    ) {
        Map<BrandBrainAttributeType, List<BrandBrainFindingDto>> grouped =
                new EnumMap<>(BrandBrainAttributeType.class);

        appendPersistedAttributes(grouped, persisted.activeAttributes());
        appendPersistedAttributes(grouped, persisted.pendingAttributes());

        Map<BrandBrainAttributeType, List<BrandBrainFindingDto>> orderedImmutable = new LinkedHashMap<>();
        for (BrandBrainAttributeType type : BrandBrainAttributeType.values()) {
            List<BrandBrainFindingDto> items = grouped.get(type);
            if (items != null && !items.isEmpty()) {
                orderedImmutable.put(type, List.copyOf(items));
            }
        }
        return Collections.unmodifiableMap(orderedImmutable);
    }

    private void appendPersistedAttributes(
            Map<BrandBrainAttributeType, List<BrandBrainFindingDto>> grouped,
            List<BrandBrainAttributeDto> attributes
    ) {
        if (attributes == null) {
            return;
        }
        for (BrandBrainAttributeDto attr : attributes) {
            if (attr == null || attr.attributeType() == null) {
                continue;
            }
            grouped.computeIfAbsent(attr.attributeType(), ignored -> new ArrayList<>())
                    .add(new BrandBrainFindingDto(
                            attr.id(),
                            attr.attributeType(),
                            attr.label(),
                            attr.description(),
                            attr.confidence(),
                            attr.hypothesis(),
                            attr.evidenceSummary(),
                            attr.source(),
                            attr.reviewStatus()
                    ));
        }
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            String trimmed = trimToNull(candidate);
            if (trimmed != null) {
                return trimmed;
            }
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record EligibleVideoBatch(
            List<YouTubeVideoAnalyticsItemDto> videos,
            Set<String> trimmedVideoIds
    ) {
    }
}
