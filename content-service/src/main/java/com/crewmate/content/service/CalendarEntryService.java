package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.CalendarEntryRequest;
import com.crewmate.content.dto.CalendarEntryResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.UpdateCalendarStatusRequest;
import com.crewmate.content.entity.CalendarEntry;
import com.crewmate.content.entity.CalendarStatus;
import com.crewmate.content.repository.CalendarEntryRepository;
import com.crewmate.content.repository.ContentLibraryRepository;
import com.crewmate.content.repository.IdeaRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Handles Content Calendar scheduling and ownership checks scoped to the authenticated creator.
 */
@Service
public class CalendarEntryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final CalendarEntryRepository calendarEntryRepository;
    private final IdeaRepository ideaRepository;
    private final ContentLibraryRepository contentLibraryRepository;

    public CalendarEntryService(
            CalendarEntryRepository calendarEntryRepository,
            IdeaRepository ideaRepository,
            ContentLibraryRepository contentLibraryRepository
    ) {
        this.calendarEntryRepository = calendarEntryRepository;
        this.ideaRepository = ideaRepository;
        this.contentLibraryRepository = contentLibraryRepository;
    }

    @Transactional
    public CalendarEntryResponse createEntry(UUID userId, CalendarEntryRequest request) {
        validateLinkedContentOwnership(userId, request.ideaId(), request.libraryItemId());

        CalendarEntry entry = new CalendarEntry();
        entry.setUserId(userId);
        entry.setTitle(request.title());
        entry.setScheduledAt(request.scheduledAt());
        entry.setPlatform(request.platform());
        entry.setStatus(request.status() != null ? request.status() : CalendarStatus.PLANNED);
        entry.setIdeaId(request.ideaId());
        entry.setLibraryItemId(request.libraryItemId());
        entry.setNotes(request.notes());

        CalendarEntry saved = calendarEntryRepository.saveAndFlush(entry);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<CalendarEntryResponse> listEntries(
            UUID userId,
            CalendarStatus status,
            Instant from,
            Instant to,
            int page,
            int size
    ) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("The 'from' date-time must not be after 'to'");
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(
                safePage,
                safeSize,
                Sort.by(Sort.Direction.ASC, "scheduledAt").and(Sort.by(Sort.Direction.ASC, "createdAt"))
        );

        Page<CalendarEntry> entriesPage = calendarEntryRepository.findAll(
                buildFilterSpecification(userId, status, from, to),
                pageable
        );

        return new PagedResponse<>(
                entriesPage.getContent().stream().map(this::toResponse).toList(),
                entriesPage.getNumber(),
                entriesPage.getSize(),
                entriesPage.getTotalElements(),
                entriesPage.getTotalPages(),
                entriesPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public CalendarEntryResponse getEntry(UUID userId, UUID entryId) {
        CalendarEntry entry = findOwnedEntry(userId, entryId);
        return toResponse(entry);
    }

    @Transactional
    public CalendarEntryResponse updateEntry(UUID userId, UUID entryId, CalendarEntryRequest request) {
        CalendarEntry entry = findOwnedEntry(userId, entryId);
        validateLinkedContentOwnership(userId, request.ideaId(), request.libraryItemId());

        entry.setTitle(request.title());
        entry.setScheduledAt(request.scheduledAt());
        entry.setPlatform(request.platform());
        if (request.status() != null) {
            entry.setStatus(request.status());
        }
        entry.setIdeaId(request.ideaId());
        entry.setLibraryItemId(request.libraryItemId());
        entry.setNotes(request.notes());

        CalendarEntry updated = calendarEntryRepository.saveAndFlush(entry);
        return toResponse(updated);
    }

    @Transactional
    public CalendarEntryResponse updateStatus(UUID userId, UUID entryId, UpdateCalendarStatusRequest request) {
        CalendarEntry entry = findOwnedEntry(userId, entryId);
        entry.setStatus(request.status());

        CalendarEntry updated = calendarEntryRepository.saveAndFlush(entry);
        return toResponse(updated);
    }

    @Transactional
    public void deleteEntry(UUID userId, UUID entryId) {
        CalendarEntry entry = findOwnedEntry(userId, entryId);
        calendarEntryRepository.delete(entry);
    }

    private CalendarEntry findOwnedEntry(UUID userId, UUID entryId) {
        return calendarEntryRepository.findByIdAndUserId(entryId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Calendar entry not found"));
    }

    private void validateLinkedContentOwnership(UUID userId, UUID ideaId, UUID libraryItemId) {
        if (ideaId != null && ideaRepository.findByIdAndUserId(ideaId, userId).isEmpty()) {
            throw new ResourceNotFoundException("Referenced idea not found");
        }
        if (libraryItemId != null && contentLibraryRepository.findByIdAndUserId(libraryItemId, userId).isEmpty()) {
            throw new ResourceNotFoundException("Referenced content item not found");
        }
    }

    private Specification<CalendarEntry> buildFilterSpecification(
            UUID userId,
            CalendarStatus status,
            Instant from,
            Instant to
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("userId"), userId));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("scheduledAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("scheduledAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private CalendarEntryResponse toResponse(CalendarEntry entry) {
        return new CalendarEntryResponse(
                entry.getId(),
                entry.getUserId(),
                entry.getTitle(),
                entry.getScheduledAt(),
                entry.getPlatform(),
                entry.getStatus(),
                entry.getIdeaId(),
                entry.getLibraryItemId(),
                entry.getNotes(),
                entry.getCreatedAt(),
                entry.getUpdatedAt()
        );
    }
}
