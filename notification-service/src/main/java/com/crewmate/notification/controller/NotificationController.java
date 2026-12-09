package com.crewmate.notification.controller;

import com.crewmate.notification.config.JwtSubjectExtractor;
import com.crewmate.notification.dto.CreateNotificationRequest;
import com.crewmate.notification.dto.MarkAllReadResponse;
import com.crewmate.notification.dto.NotificationResponse;
import com.crewmate.notification.dto.PagedResponse;
import com.crewmate.notification.dto.UnreadCountResponse;
import com.crewmate.notification.service.NotificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for managing the authenticated creator's notifications.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /**
     * Temporary endpoint for manual Bruno testing prior to Kafka integration.
     * Will be restricted or removed once notifications are ingested via Kafka events.
     */
    @PostMapping
    public ResponseEntity<NotificationResponse> createNotification(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateNotificationRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(notificationService.createNotification(userId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<NotificationResponse>> listNotifications(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(notificationService.listNotifications(userId, page, size));
    }

    @GetMapping("/unread")
    public ResponseEntity<PagedResponse<NotificationResponse>> listUnreadNotifications(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(notificationService.listUnreadNotifications(userId, page, size));
    }

    @GetMapping("/unread/count")
    public ResponseEntity<UnreadCountResponse> getUnreadCount(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(notificationService.getUnreadCount(userId));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<NotificationResponse> markAsRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(notificationService.markAsRead(userId, id));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<MarkAllReadResponse> markAllAsRead(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(notificationService.markAllAsRead(userId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteNotification(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        notificationService.deleteNotification(userId, id);
        return ResponseEntity.noContent().build();
    }
}
