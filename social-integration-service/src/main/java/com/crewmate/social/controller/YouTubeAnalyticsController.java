package com.crewmate.social.controller;

import com.crewmate.social.dto.ChannelAnalyticsResponse;
import com.crewmate.social.dto.VideoAnalyticsDetailResponse;
import com.crewmate.social.dto.VideoAnalyticsPageResponse;
import com.crewmate.social.security.JwtSubjectExtractor;
import com.crewmate.social.service.YouTubeAnalyticsService;
import com.crewmate.social.service.YouTubeVideoAnalyticsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Authenticated endpoints for retrieving live YouTube Analytics metrics for an owned connected account.
 */
@RestController
@RequestMapping("/api/integrations/accounts/{accountId}/analytics")
public class YouTubeAnalyticsController {

    private final YouTubeAnalyticsService youTubeAnalyticsService;
    private final YouTubeVideoAnalyticsService youTubeVideoAnalyticsService;

    public YouTubeAnalyticsController(
            YouTubeAnalyticsService youTubeAnalyticsService,
            YouTubeVideoAnalyticsService youTubeVideoAnalyticsService
    ) {
        this.youTubeAnalyticsService = youTubeAnalyticsService;
        this.youTubeVideoAnalyticsService = youTubeVideoAnalyticsService;
    }

    @GetMapping("/channel")
    public ResponseEntity<ChannelAnalyticsResponse> getChannelAnalytics(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID accountId,
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(
                youTubeAnalyticsService.getChannelAnalytics(userId, accountId, startDate, endDate)
        );
    }

    @GetMapping("/videos")
    public ResponseEntity<VideoAnalyticsPageResponse> listVideoAnalytics(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID accountId,
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(name = "pageToken", required = false) String pageToken,
            @RequestParam(name = "size", required = false) Integer size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(
                youTubeVideoAnalyticsService.listVideoAnalytics(
                        userId, accountId, startDate, endDate, pageToken, size
                )
        );
    }

    @GetMapping("/videos/{videoId}")
    public ResponseEntity<VideoAnalyticsDetailResponse> getVideoAnalyticsDetail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID accountId,
            @PathVariable String videoId,
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(
                youTubeVideoAnalyticsService.getVideoAnalyticsDetail(
                        userId, accountId, videoId, startDate, endDate
                )
        );
    }
}
