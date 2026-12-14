package com.crewmate.social.service;

import com.crewmate.social.dto.DailyMetricPoint;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.service.YouTubeAnalyticsClient.AnalyticsReportTable;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Shared Pacific Time date-window resolution, inclusive range validation, page-size validation,
 * and active YouTube account/scope validation reused across YouTube Analytics services.
 */
final class YouTubeAnalyticsValidationSupport {

    static final String YOUTUBE_READONLY_SCOPE =
            "https://www.googleapis.com/auth/youtube.readonly";
    static final String YOUTUBE_ANALYTICS_SCOPE =
            "https://www.googleapis.com/auth/yt-analytics.readonly";

    static final ZoneId YOUTUBE_REPORTING_ZONE = ZoneId.of("America/Los_Angeles");
    static final long DEFAULT_REPORTING_LAG_DAYS = 2L;
    static final long DEFAULT_INCLUSIVE_RANGE_DAYS = 28L;
    static final long MAX_INCLUSIVE_RANGE_DAYS = 365L;

    static final int DEFAULT_VIDEO_PAGE_SIZE = 10;
    static final int MIN_VIDEO_PAGE_SIZE = 1;
    static final int MAX_VIDEO_PAGE_SIZE = 10;
    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    private YouTubeAnalyticsValidationSupport() {
    }

    /**
     * Resolves omitted {@code startDate}/{@code endDate} values against {@code America/Los_Angeles}
     * with a conservative 2-day reporting lag and a 28-day inclusive window, preserves explicit dates,
     * and enforces {@code startDate <= endDate} and max 365 inclusive calendar days.
     */
    static ResolvedDateRange resolveAndValidateDateRange(
            Clock clock,
            LocalDate startDate,
            LocalDate endDate
    ) {
        LocalDate reportingTodayPt = LocalDate.now(clock.withZone(YOUTUBE_REPORTING_ZONE));
        LocalDate resolvedEndDate = endDate != null
                ? endDate
                : reportingTodayPt.minusDays(DEFAULT_REPORTING_LAG_DAYS);
        LocalDate resolvedStartDate = startDate != null
                ? startDate
                : resolvedEndDate.minusDays(DEFAULT_INCLUSIVE_RANGE_DAYS - 1);

        validateDateRange(resolvedStartDate, resolvedEndDate);
        return new ResolvedDateRange(resolvedStartDate, resolvedEndDate);
    }

    static void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("startDate and endDate are required");
        }
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("startDate must not be after endDate");
        }
        long inclusiveDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (inclusiveDays > MAX_INCLUSIVE_RANGE_DAYS) {
            throw new IllegalArgumentException(
                    "Reporting date range must not exceed " + MAX_INCLUSIVE_RANGE_DAYS + " inclusive days"
            );
        }
    }

    /**
     * Validates cursor-pagination page size for YouTube video listing (default 10, range 1..10).
     */
    static int validateVideoPageSize(Integer size) {
        int resolvedSize = size != null ? size : DEFAULT_VIDEO_PAGE_SIZE;
        if (resolvedSize < MIN_VIDEO_PAGE_SIZE || resolvedSize > MAX_VIDEO_PAGE_SIZE) {
            throw new IllegalArgumentException(
                    "Page size must be between " + MIN_VIDEO_PAGE_SIZE + " and " + MAX_VIDEO_PAGE_SIZE
            );
        }
        return resolvedSize;
    }

    /**
     * Validates that the resolved account is an active YouTube account with a channel ID
     * and every required OAuth scope.
     */
    static void validateActiveYouTubeAccount(
            SocialAccountService socialAccountService,
            SocialAccount account,
            List<String> requiredScopes
    ) {
        if (account.getPlatform() != SocialPlatform.YOUTUBE) {
            throw new SocialIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "Analytics is not supported for this platform"
            );
        }
        if (account.getStatus() == SocialConnectionStatus.DISCONNECTED) {
            throw new SocialIntegrationException(
                    HttpStatus.CONFLICT,
                    "Social account is disconnected. Please reconnect your account."
            );
        }
        if (account.getStatus() == SocialConnectionStatus.NEEDS_REAUTH
                || account.getStatus() == SocialConnectionStatus.REVOKED) {
            if (account.getStatus() == SocialConnectionStatus.REVOKED) {
                socialAccountService.markNeedsReauth(account.getUserId(), account.getId());
            }
            throw new GoogleAuthorizationRevokedException();
        }
        if (account.getStatus() != SocialConnectionStatus.ACTIVE) {
            throw new SocialIntegrationException(
                    HttpStatus.CONFLICT,
                    "Social account is not active. Please reconnect your account."
            );
        }

        Set<String> grantedScopeSet = parseGrantedScopeSet(account.getGrantedScopes());
        for (String requiredScope : requiredScopes) {
            if (!grantedScopeSet.contains(requiredScope)) {
                throw new SocialIntegrationException(
                        HttpStatus.FORBIDDEN,
                        "Connected YouTube account does not have the required YouTube Analytics permission"
                );
            }
        }

        if (account.getExternalAccountId() == null || account.getExternalAccountId().isBlank()) {
            throw new SocialIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "Connected YouTube account is missing channel identifier"
            );
        }
    }

    private static Set<String> parseGrantedScopeSet(String grantedScopes) {
        if (grantedScopes == null || grantedScopes.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(grantedScopes.trim().split("\\s+"))
                .filter(scope -> !scope.isBlank())
                .collect(Collectors.toSet());
    }

    /**
     * Validates a YouTube video identifier before constructing upstream queries or filters.
     */
    static String validateVideoId(String videoId) {
        if (videoId == null || videoId.isBlank()) {
            throw new IllegalArgumentException("videoId must not be blank");
        }
        String trimmed = videoId.trim();
        if (!VIDEO_ID_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Invalid YouTube video ID format");
        }
        return trimmed;
    }

    /**
     * Maps YouTube Analytics {@code dimensions=day} rows into chronologically sorted {@link DailyMetricPoint}s
     * without fabricating missing dates or clamping negative values.
     */
    static List<DailyMetricPoint> mapDailyMetrics(AnalyticsReportTable dailyReport) {
        if (dailyReport == null || dailyReport.isEmpty()) {
            return List.of();
        }
        return dailyReport.rows().stream()
                .filter(Objects::nonNull)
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

    record ResolvedDateRange(LocalDate startDate, LocalDate endDate) {
    }
}
