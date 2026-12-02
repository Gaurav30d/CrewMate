package com.crewmate.content.controller;

import com.crewmate.content.dto.CalendarEntryRequest;
import com.crewmate.content.dto.CalendarEntryResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.UpdateCalendarStatusRequest;
import com.crewmate.content.entity.CalendarStatus;
import com.crewmate.content.security.JwtSubjectExtractor;
import com.crewmate.content.service.CalendarEntryService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * REST endpoints for managing the authenticated creator's Content Calendar.
 */
@RestController
@RequestMapping("/api/calendar")
public class CalendarController {

    private final CalendarEntryService calendarEntryService;

    public CalendarController(CalendarEntryService calendarEntryService) {
        this.calendarEntryService = calendarEntryService;
    }

    @PostMapping
    public ResponseEntity<CalendarEntryResponse> createEntry(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CalendarEntryRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(calendarEntryService.createEntry(userId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<CalendarEntryResponse>> listEntries(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) CalendarStatus status,
            @RequestParam(required = false) OffsetDateTime from,
            @RequestParam(required = false) OffsetDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        Instant fromInstant = from != null ? from.toInstant() : null;
        Instant toInstant = to != null ? to.toInstant() : null;
        return ResponseEntity.ok(calendarEntryService.listEntries(userId, status, fromInstant, toInstant, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CalendarEntryResponse> getEntry(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(calendarEntryService.getEntry(userId, id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CalendarEntryResponse> updateEntry(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody CalendarEntryRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(calendarEntryService.updateEntry(userId, id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<CalendarEntryResponse> updateStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCalendarStatusRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(calendarEntryService.updateStatus(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteEntry(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        calendarEntryService.deleteEntry(userId, id);
        return ResponseEntity.noContent().build();
    }
}
