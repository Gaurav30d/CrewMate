package com.crewmate.social.service;

import com.crewmate.social.dto.ChannelAnalyticsResponse;
import com.crewmate.social.dto.ChannelAnalyticsSummary;
import com.crewmate.social.dto.DailyMetricPoint;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsReportTable;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Retrieves live channel-level aggregate and daily YouTube Analytics metrics
 * for an authenticated creator's connected YouTube account.
 */
@Service
public class YouTubeAnalyticsService {

    public static final String REQUIRED_ANALYTICS_SCOPE =
            "https://www.googleapis.com/auth/yt-analytics.readonly";
    public static final String CHANNEL_METRICS =
            "views,estimatedMinutesWatched,averageViewDuration,likes,comments,shares,subscribersGained,subscribersLost";
    /**
     * YouTube Analytics API v2 interprets {@code startDate} and {@code endDate} in Pacific Time (PT).
     */
    public static final ZoneId YOUTUBE_REPORTING_ZONE =
            YouTubeAnalyticsValidationSupport.YOUTUBE_REPORTING_ZONE;
    /**
     * Conservative 2-day lag behind current Pacific Time to avoid querying unprocessed reporting days.
     */
    public static final long DEFAULT_REPORTING_LAG_DAYS =
            YouTubeAnalyticsValidationSupport.DEFAULT_REPORTING_LAG_DAYS;
    /**
     * Inclusive default calendar-day window (28 days total, including both startDate and endDate).
     */
    public static final long DEFAULT_INCLUSIVE_RANGE_DAYS =
            YouTubeAnalyticsValidationSupport.DEFAULT_INCLUSIVE_RANGE_DAYS;
    /**
     * Inclusive maximum allowed calendar-day span (365 days total, including both startDate and endDate).
     */
    public static final long MAX_INCLUSIVE_RANGE_DAYS =
            YouTubeAnalyticsValidationSupport.MAX_INCLUSIVE_RANGE_DAYS;

    private static final Logger log = LoggerFactory.getLogger(YouTubeAnalyticsService.class);

    private final SocialAccountService socialAccountService;
    private final YouTubeAccessTokenResolver tokenResolver;
    private final YouTubeAnalyticsClient analyticsClient;
    private final Clock clock;

    public YouTubeAnalyticsService(
            SocialAccountService socialAccountService,
            YouTubeAccessTokenResolver tokenResolver,
            YouTubeAnalyticsClient analyticsClient,
            Clock clock
    ) {
        this.socialAccountService = socialAccountService;
        this.tokenResolver = tokenResolver;
        this.analyticsClient = analyticsClient;
        this.clock = clock;
    }

    /**
     * Fetches aggregate and daily channel analytics for an owned YouTube account within the requested date window.
     *
     * <p>When omitted, {@code endDate} defaults to {@code America/Los_Angeles} today minus 2 days to account for
     * YouTube Analytics reporting timezone and 48-72h data processing latency, and {@code startDate} defaults to a
     * 28-calendar-day inclusive window ending on {@code endDate}. Explicit dates are used unchanged.
     */
    public ChannelAnalyticsResponse getChannelAnalytics(
            UUID userId,
            UUID accountId,
            LocalDate startDate,
            LocalDate endDate
    ) {
        YouTubeAnalyticsValidationSupport.ResolvedDateRange dateRange =
                YouTubeAnalyticsValidationSupport.resolveAndValidateDateRange(clock, startDate, endDate);
        LocalDate resolvedStartDate = dateRange.startDate();
        LocalDate resolvedEndDate = dateRange.endDate();

        SocialAccount account = socialAccountService.getOwnedAccount(userId, accountId);
        YouTubeAnalyticsValidationSupport.validateActiveYouTubeAccount(
                socialAccountService,
                account,
                List.of(REQUIRED_ANALYTICS_SCOPE)
        );

        String channelId = account.getExternalAccountId();
        ChannelReports reports = tokenResolver.executeWithValidAccessToken(account, accessToken -> {
            AnalyticsReportTable aggregateReport = analyticsClient.queryChannelReport(
                    accessToken,
                    channelId,
                    resolvedStartDate,
                    resolvedEndDate,
                    CHANNEL_METRICS,
                    null,
                    null
            );
            AnalyticsReportTable dailyReport = analyticsClient.queryChannelReport(
                    accessToken,
                    channelId,
                    resolvedStartDate,
                    resolvedEndDate,
                    CHANNEL_METRICS,
                    "day",
                    "day"
            );
            return new ChannelReports(aggregateReport, dailyReport);
        });

        ChannelAnalyticsSummary summary = mapSummary(reports.aggregate());
        List<DailyMetricPoint> dailyMetrics = mapDailyMetrics(reports.daily());

        log.info(
                "Retrieved YouTube channel analytics accountId={} userId={} daysCount={}",
                accountId,
                userId,
                dailyMetrics.size()
        );

        return new ChannelAnalyticsResponse(
                account.getId(),
                channelId,
                account.getExternalAccountName(),
                resolvedStartDate,
                resolvedEndDate,
                summary,
                dailyMetrics
        );
    }

    private ChannelAnalyticsSummary mapSummary(AnalyticsReportTable aggregateReport) {
        if (aggregateReport == null || aggregateReport.isEmpty()) {
            return ChannelAnalyticsSummary.empty();
        }
        AnalyticsRow row = aggregateReport.rows().get(0);
        return new ChannelAnalyticsSummary(
                row.getLong("views"),
                row.getLong("estimatedMinutesWatched"),
                row.getRoundedSeconds("averageViewDuration"),
                row.getLong("likes"),
                row.getLong("comments"),
                row.getLong("shares"),
                row.getLong("subscribersGained"),
                row.getLong("subscribersLost")
        );
    }

    private List<DailyMetricPoint> mapDailyMetrics(AnalyticsReportTable dailyReport) {
        if (dailyReport == null || dailyReport.isEmpty()) {
            return List.of();
        }
        return dailyReport.rows().stream()
                .map(row -> new DailyMetricPoint(
                        row.getLocalDate("day"),
                        row.getLong("views"),
                        row.getLong("estimatedMinutesWatched"),
                        row.getRoundedSeconds("averageViewDuration"),
                        row.getLong("likes"),
                        row.getLong("comments"),
                        row.getLong("shares"),
                        row.getLong("subscribersGained"),
                        row.getLong("subscribersLost")
                ))
                .sorted(Comparator.comparing(DailyMetricPoint::date))
                .toList();
    }

    private record ChannelReports(
            AnalyticsReportTable aggregate,
            AnalyticsReportTable daily
    ) {
    }
}
