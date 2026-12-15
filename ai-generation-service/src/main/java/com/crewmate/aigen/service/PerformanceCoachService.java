package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.common.exception.InvalidAnalyticsRequestException;
import com.crewmate.aigen.dto.AnalyticsPeriod;
import com.crewmate.aigen.dto.CoachRecommendation;
import com.crewmate.aigen.dto.ImprovementOpportunity;
import com.crewmate.aigen.dto.MonthlyChannelAnalyticsComparisonDto;
import com.crewmate.aigen.dto.MonthlyComparisonWindow;
import com.crewmate.aigen.dto.NextVideoIdea;
import com.crewmate.aigen.dto.PerformanceAssessment;
import com.crewmate.aigen.dto.PerformanceCoachRequest;
import com.crewmate.aigen.dto.PerformanceCoachResponse;
import com.crewmate.aigen.dto.PerformanceStrength;
import com.crewmate.aigen.dto.PerformanceTrend;
import com.crewmate.aigen.dto.RecommendationPriority;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsPageDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Retrieves monthly YouTube channel and sampled video analytics from Social Integration Service
 * and generates a grounded AI Performance Coach report via Gemini in a single invocation.
 */
@Service
public class PerformanceCoachService {

    static final int MAX_SAMPLED_VIDEOS = 10;
    private static final int MAX_STRENGTHS = 5;
    private static final int MAX_IMPROVEMENT_OPPORTUNITIES = 5;
    private static final int REQUIRED_RECOMMENDATIONS = 5;
    private static final int REQUIRED_NEXT_VIDEO_IDEAS = 3;

    private static final String SAFE_UPSTREAM_ERROR =
            "Failed to retrieve YouTube analytics. Please try again later.";
    private static final String SAFE_PROVIDER_ERROR =
            "Failed to generate performance coaching report. Please try again later.";

    private static final Logger log = LoggerFactory.getLogger(PerformanceCoachService.class);

    private final SocialAnalyticsClient socialAnalyticsClient;
    private final ChatClient chatClient;
    private final PerformanceCoachPromptBuilder promptBuilder;
    private final Clock clock;

    public PerformanceCoachService(
            SocialAnalyticsClient socialAnalyticsClient,
            ChatClient chatClient,
            PerformanceCoachPromptBuilder promptBuilder,
            Clock clock
    ) {
        this.socialAnalyticsClient = socialAnalyticsClient;
        this.chatClient = chatClient;
        this.promptBuilder = promptBuilder;
        this.clock = clock;
    }

    /**
     * Resolves the monthly reporting comparison window, fetches channel and sampled video analytics,
     * and generates a structured coaching report without persisting any data.
     */
    public PerformanceCoachResponse analyzePerformance(
            UUID userId,
            PerformanceCoachRequest request,
            String bearerToken
    ) {
        Objects.requireNonNull(userId, "Authenticated user ID is required");
        Objects.requireNonNull(request, "Performance coach request is required");
        if (request.accountId() == null) {
            throw new InvalidAnalyticsRequestException("Account ID is required");
        }

        MonthlyComparisonWindow window = MonthlyComparisonDateResolver.resolveForMonth(clock, request.month());
        MonthlyChannelAnalyticsComparisonDto comparison = socialAnalyticsClient.fetchChannelAnalyticsComparison(
                request.accountId(),
                window,
                bearerToken
        );
        YouTubeVideoAnalyticsPageDto videoPage = socialAnalyticsClient.fetchVideoAnalytics(
                request.accountId(),
                window.currentStartDate(),
                window.currentEndDate(),
                MAX_SAMPLED_VIDEOS,
                bearerToken
        );

        validateRetrievedAnalytics(request.accountId(), comparison, videoPage);
        PerformanceComparisonAnalyzer.DeterministicComparisonResult comparisonResult =
                PerformanceComparisonAnalyzer.analyze(comparison, videoPage);

        GeneratedCoachPayload payload;
        try {
            payload = chatClient.prompt()
                    .system(promptBuilder.buildSystemPrompt())
                    .user(promptBuilder.buildUserPrompt(comparison, videoPage, comparisonResult))
                    .call()
                    .entity(GeneratedCoachPayload.class);
        } catch (RuntimeException ex) {
            log.warn("Performance coach provider call failed accountId={} exceptionType={}",
                    request.accountId(), ex.getClass().getSimpleName());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR, ex);
        }

        return validateAndBuildResponse(
                request.accountId(),
                window,
                comparison,
                comparisonResult,
                payload
        );
    }

    private void validateRetrievedAnalytics(
            UUID accountId,
            MonthlyChannelAnalyticsComparisonDto comparison,
            YouTubeVideoAnalyticsPageDto videoPage
    ) {
        if (comparison == null
                || comparison.currentPeriod() == null
                || comparison.currentPeriod().summary() == null
                || comparison.previousPeriod() == null
                || comparison.previousPeriod().summary() == null
                || videoPage == null) {
            log.warn("Social Integration Service returned incomplete analytics for accountId={}", accountId);
            throw new AiGenerationException(HttpStatus.BAD_GATEWAY, SAFE_UPSTREAM_ERROR);
        }
    }

    private PerformanceCoachResponse validateAndBuildResponse(
            UUID accountId,
            MonthlyComparisonWindow window,
            MonthlyChannelAnalyticsComparisonDto comparison,
            PerformanceComparisonAnalyzer.DeterministicComparisonResult comparisonResult,
            GeneratedCoachPayload payload
    ) {
        if (payload == null) {
            log.warn("Performance coach validation failed: accountId={} field=payload reason=null", accountId);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        PerformanceAssessment assessment = validateAssessment(
                accountId,
                payload.performanceAssessment(),
                comparisonResult.expectedTrend()
        );
        List<PerformanceStrength> strengths = validateStrengths(accountId, payload.strengths());
        List<ImprovementOpportunity> opportunities = validateOpportunities(accountId, payload.improvementOpportunities());
        List<CoachRecommendation> recommendations = validateRecommendations(accountId, payload.recommendations());
        List<NextVideoIdea> videoIdeas = validateNextVideoIdeas(accountId, payload.nextVideoIdeas());
        List<String> limitations = normalizeStringList(payload.analysisLimitations());

        if (limitations.isEmpty()) {
            log.warn("Performance coach validation failed: accountId={} field=analysisLimitations reason=empty",
                    accountId);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }

        String channelName = resolveChannelName(comparison);
        return new PerformanceCoachResponse(
                accountId,
                channelName,
                window.targetMonth(),
                new AnalyticsPeriod(window.currentStartDate(), window.currentEndDate()),
                new AnalyticsPeriod(window.previousStartDate(), window.previousEndDate()),
                assessment,
                strengths,
                opportunities,
                recommendations,
                videoIdeas,
                limitations
        );
    }

    private PerformanceAssessment validateAssessment(
            UUID accountId,
            GeneratedAssessment candidate,
            PerformanceTrend expectedTrend
    ) {
        if (candidate == null || candidate.trend() == null) {
            log.warn("Performance coach validation failed: accountId={} field=performanceAssessment.trend reason=null",
                    accountId);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        if (candidate.trend() != expectedTrend) {
            log.warn("Performance coach validation failed: accountId={} field=performanceAssessment.trend reason=contradicts_deterministic expectedTrend={} actualTrend={}",
                    accountId, expectedTrend, candidate.trend());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        String summary = requireNonBlank(accountId, candidate.summary(), "performanceAssessment.summary");
        List<String> keyEvidence = normalizeStringList(candidate.keyEvidence());
        if (keyEvidence.isEmpty()) {
            log.warn("Performance coach validation failed: accountId={} field=performanceAssessment.keyEvidence reason=empty",
                    accountId);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        return new PerformanceAssessment(expectedTrend, summary, keyEvidence);
    }

    private List<PerformanceStrength> validateStrengths(UUID accountId, List<GeneratedStrength> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        if (candidates.size() > MAX_STRENGTHS) {
            log.warn("Performance coach validation failed: accountId={} field=strengths reason=exceeds_max count={}",
                    accountId, candidates.size());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        List<PerformanceStrength> normalized = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            GeneratedStrength item = candidates.get(i);
            if (item == null) {
                log.warn("Performance coach validation failed: accountId={} field=strengths[{}] reason=null",
                        accountId, i);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            normalized.add(new PerformanceStrength(
                    requireNonBlank(accountId, item.title(), "strengths.title"),
                    requireNonBlank(accountId, item.explanation(), "strengths.explanation"),
                    requireNonBlank(accountId, item.supportingEvidence(), "strengths.supportingEvidence")
            ));
        }
        return List.copyOf(normalized);
    }

    private List<ImprovementOpportunity> validateOpportunities(
            UUID accountId,
            List<GeneratedOpportunity> candidates
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        if (candidates.size() > MAX_IMPROVEMENT_OPPORTUNITIES) {
            log.warn("Performance coach validation failed: accountId={} field=improvementOpportunities reason=exceeds_max count={}",
                    accountId, candidates.size());
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        List<ImprovementOpportunity> normalized = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            GeneratedOpportunity item = candidates.get(i);
            if (item == null) {
                log.warn("Performance coach validation failed: accountId={} field=improvementOpportunities[{}] reason=null",
                        accountId, i);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            normalized.add(new ImprovementOpportunity(
                    requireNonBlank(accountId, item.title(), "improvementOpportunities.title"),
                    requireNonBlank(accountId, item.explanation(), "improvementOpportunities.explanation"),
                    requireNonBlank(accountId, item.supportingEvidence(), "improvementOpportunities.supportingEvidence"),
                    requireNonBlank(accountId, item.practicalAction(), "improvementOpportunities.practicalAction")
            ));
        }
        return List.copyOf(normalized);
    }

    private List<CoachRecommendation> validateRecommendations(
            UUID accountId,
            List<GeneratedRecommendation> candidates
    ) {
        if (candidates == null || candidates.size() != REQUIRED_RECOMMENDATIONS) {
            log.warn("Performance coach validation failed: accountId={} field=recommendations reason=invalid_count count={}",
                    accountId, candidates != null ? candidates.size() : 0);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        List<CoachRecommendation> normalized = new ArrayList<>(REQUIRED_RECOMMENDATIONS);
        for (int i = 0; i < candidates.size(); i++) {
            GeneratedRecommendation item = candidates.get(i);
            if (item == null || item.priority() == null) {
                log.warn("Performance coach validation failed: accountId={} field=recommendations[{}] reason=null_or_missing_priority",
                        accountId, i);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            normalized.add(new CoachRecommendation(
                    requireNonBlank(accountId, item.title(), "recommendations.title"),
                    requireNonBlank(accountId, item.description(), "recommendations.description"),
                    requireNonBlank(accountId, item.reason(), "recommendations.reason"),
                    item.priority(),
                    requireNonBlank(accountId, item.supportingEvidence(), "recommendations.supportingEvidence"),
                    requireNonBlank(accountId, item.nextStep(), "recommendations.nextStep")
            ));
        }
        return List.copyOf(normalized);
    }

    private List<NextVideoIdea> validateNextVideoIdeas(UUID accountId, List<GeneratedNextVideoIdea> candidates) {
        if (candidates == null || candidates.size() != REQUIRED_NEXT_VIDEO_IDEAS) {
            log.warn("Performance coach validation failed: accountId={} field=nextVideoIdeas reason=invalid_count count={}",
                    accountId, candidates != null ? candidates.size() : 0);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        List<NextVideoIdea> normalized = new ArrayList<>(REQUIRED_NEXT_VIDEO_IDEAS);
        for (int i = 0; i < candidates.size(); i++) {
            GeneratedNextVideoIdea item = candidates.get(i);
            if (item == null) {
                log.warn("Performance coach validation failed: accountId={} field=nextVideoIdeas[{}] reason=null",
                        accountId, i);
                throw new AiGenerationException(SAFE_PROVIDER_ERROR);
            }
            normalized.add(new NextVideoIdea(
                    requireNonBlank(accountId, item.suggestedTitle(), "nextVideoIdeas.suggestedTitle"),
                    requireNonBlank(accountId, item.concept(), "nextVideoIdeas.concept"),
                    requireNonBlank(accountId, item.suggestedHook(), "nextVideoIdeas.suggestedHook"),
                    requireNonBlank(accountId, item.whyWorthTesting(), "nextVideoIdeas.whyWorthTesting"),
                    requireNonBlank(accountId, item.observedSignal(), "nextVideoIdeas.observedSignal")
            ));
        }
        return List.copyOf(normalized);
    }

    private String requireNonBlank(UUID accountId, String value, String fieldName) {
        String trimmed = normalizeOptional(value);
        if (trimmed == null) {
            log.warn("Performance coach validation failed: accountId={} field={} reason=null_or_blank",
                    accountId, fieldName);
            throw new AiGenerationException(SAFE_PROVIDER_ERROR);
        }
        return trimmed;
    }

    private List<String> normalizeStringList(List<String> rawValues) {
        if (rawValues == null || rawValues.isEmpty()) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>(rawValues.size());
        for (String item : rawValues) {
            String trimmed = normalizeOptional(item);
            if (trimmed != null) {
                normalized.add(trimmed);
            }
        }
        return List.copyOf(normalized);
    }

    private String resolveChannelName(MonthlyChannelAnalyticsComparisonDto comparison) {
        String currentName = normalizeOptional(comparison.currentPeriod().channelName());
        return currentName != null ? currentName : normalizeOptional(comparison.previousPeriod().channelName());
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    record GeneratedCoachPayload(
            @ToolParam(required = true, description = "Overall performance assessment with trend, concise summary, and key observed evidence")
            GeneratedAssessment performanceAssessment,

            @ToolParam(required = true, description = "Up to 5 identified channel strengths grounded in supplied analytics")
            List<GeneratedStrength> strengths,

            @ToolParam(required = true, description = "Up to 5 improvement opportunities grounded in supplied analytics")
            List<GeneratedOpportunity> improvementOpportunities,

            @ToolParam(required = true, description = "Exactly 5 specific, actionable recommendations with priority and next steps")
            List<GeneratedRecommendation> recommendations,

            @ToolParam(required = true, description = "Exactly 3 data-inspired next video ideas grounded in channel or sampled video signals")
            List<GeneratedNextVideoIdea> nextVideoIdeas,

            @ToolParam(required = true, description = "Analytical limitations such as 10-video playlist sampling, partial month windows, unprovided metrics, or insufficient baseline data")
            List<String> analysisLimitations
    ) {
    }

    record GeneratedAssessment(
            @ToolParam(required = true, description = "Must match deterministicTrend: IMPROVED, DECLINED, STABLE, MIXED, or INSUFFICIENT_DATA")
            PerformanceTrend trend,

            @ToolParam(required = true, description = "Concise overall performance assessment")
            String summary,

            @ToolParam(required = true, description = "Non-empty list of key analytics evidence supporting the assessment")
            List<String> keyEvidence
    ) {
    }

    record GeneratedStrength(
            @ToolParam(required = true, description = "Strength title")
            String title,

            @ToolParam(required = true, description = "Concise grounded explanation using only supplied metrics; never treat averageViewDurationSeconds alone as proof of audience retention")
            String explanation,

            @ToolParam(required = true, description = "Exact analytics evidence from supplied data")
            String supportingEvidence
    ) {
    }

    record GeneratedOpportunity(
            @ToolParam(required = true, description = "Opportunity title")
            String title,

            @ToolParam(required = true, description = "Concise grounded explanation using only supplied metrics; never treat averageViewDurationSeconds alone as proof of audience retention")
            String explanation,

            @ToolParam(required = true, description = "Exact analytics evidence from supplied data")
            String supportingEvidence,

            @ToolParam(required = true, description = "Practical action the creator can take")
            String practicalAction
    ) {
    }

    record GeneratedRecommendation(
            @ToolParam(required = true, description = "Recommendation title")
            String title,

            @ToolParam(required = true, description = "Specific actionable description")
            String description,

            @ToolParam(required = true, description = "Reason grounded in observed evidence or clear hypothesis wording; frame retention suggestions as hypotheses rather than conclusions")
            String reason,

            @ToolParam(required = true, description = "Suggested priority: HIGH, MEDIUM, or LOW")
            RecommendationPriority priority,

            @ToolParam(required = true, description = "Supporting metric or observed evidence")
            String supportingEvidence,

            @ToolParam(required = true, description = "Practical next step to execute")
            String nextStep
    ) {
    }

    record GeneratedNextVideoIdea(
            @ToolParam(required = true, description = "Suggested video title")
            String suggestedTitle,

            @ToolParam(required = true, description = "Core video concept")
            String concept,

            @ToolParam(required = true, description = "Suggested opening hook")
            String suggestedHook,

            @ToolParam(required = true, description = "Why this idea is worth testing")
            String whyWorthTesting,

            @ToolParam(required = true, description = "Observed performance signal or baseline note inspiring the idea")
            String observedSignal
    ) {
    }
}
