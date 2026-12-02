package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.CalendarEntryRequest;
import com.crewmate.content.dto.CalendarEntryResponse;
import com.crewmate.content.dto.UpdateCalendarStatusRequest;
import com.crewmate.content.entity.CalendarEntry;
import com.crewmate.content.entity.CalendarStatus;
import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.Idea;
import com.crewmate.content.repository.CalendarEntryRepository;
import com.crewmate.content.repository.ContentLibraryRepository;
import com.crewmate.content.repository.IdeaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalendarEntryServiceTest {

    @Mock
    private CalendarEntryRepository calendarEntryRepository;

    @Mock
    private IdeaRepository ideaRepository;

    @Mock
    private ContentLibraryRepository contentLibraryRepository;

    @InjectMocks
    private CalendarEntryService calendarEntryService;

    @Test
    void createEntryValidatesLinkedContentOwnershipAndDefaultsStatusToPlanned() {
        UUID userId = UUID.randomUUID();
        UUID ideaId = UUID.randomUUID();
        UUID libraryItemId = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();
        Instant scheduledAt = Instant.parse("2026-12-10T14:30:00Z");

        when(ideaRepository.findByIdAndUserId(ideaId, userId)).thenReturn(Optional.of(new Idea()));
        when(contentLibraryRepository.findByIdAndUserId(libraryItemId, userId))
                .thenReturn(Optional.of(new ContentLibraryItem()));
        when(calendarEntryRepository.saveAndFlush(any(CalendarEntry.class))).thenAnswer(invocation -> {
            CalendarEntry entity = invocation.getArgument(0);
            entity.setId(entryId);
            entity.setCreatedAt(Instant.now());
            entity.setUpdatedAt(Instant.now());
            return entity;
        });

        CalendarEntryRequest request = new CalendarEntryRequest(
                "  YouTube Short: JWT Pitfalls  ",
                scheduledAt,
                "  YouTube  ",
                null,
                ideaId,
                libraryItemId,
                "  Record intro first  "
        );

        CalendarEntryResponse response = calendarEntryService.createEntry(userId, request);

        assertThat(response.id()).isEqualTo(entryId);
        assertThat(response.title()).isEqualTo("YouTube Short: JWT Pitfalls");
        assertThat(response.platform()).isEqualTo("YouTube");
        assertThat(response.status()).isEqualTo(CalendarStatus.PLANNED);
        assertThat(response.ideaId()).isEqualTo(ideaId);
        assertThat(response.libraryItemId()).isEqualTo(libraryItemId);
        assertThat(response.notes()).isEqualTo("Record intro first");
    }

    @Test
    void createEntryRejectsForeignOrMissingIdeaAndLibraryItem() {
        UUID userId = UUID.randomUUID();
        UUID foreignIdeaId = UUID.randomUUID();
        UUID foreignLibraryId = UUID.randomUUID();

        when(ideaRepository.findByIdAndUserId(foreignIdeaId, userId)).thenReturn(Optional.empty());

        CalendarEntryRequest badIdeaRequest = new CalendarEntryRequest(
                "Title",
                Instant.parse("2026-12-10T10:00:00Z"),
                "YouTube",
                null,
                foreignIdeaId,
                null,
                null
        );

        assertThatThrownBy(() -> calendarEntryService.createEntry(userId, badIdeaRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Referenced idea not found");

        when(contentLibraryRepository.findByIdAndUserId(foreignLibraryId, userId)).thenReturn(Optional.empty());

        CalendarEntryRequest badLibraryRequest = new CalendarEntryRequest(
                "Title",
                Instant.parse("2026-12-10T10:00:00Z"),
                "Instagram",
                null,
                null,
                foreignLibraryId,
                null
        );

        assertThatThrownBy(() -> calendarEntryService.createEntry(userId, badLibraryRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Referenced content item not found");

        verify(calendarEntryRepository, never()).saveAndFlush(any());
    }

    @Test
    void listEntriesRejectsInvalidDateRangeAndSortsAscendingByScheduledAt() {
        UUID userId = UUID.randomUUID();
        Instant from = Instant.parse("2026-12-15T00:00:00Z");
        Instant to = Instant.parse("2026-12-10T00:00:00Z");

        assertThatThrownBy(() -> calendarEntryService.listEntries(userId, null, from, to, 0, 20))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("from");

        when(calendarEntryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        calendarEntryService.listEntries(userId, CalendarStatus.READY, to, from, -1, 250);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(calendarEntryRepository).findAll(any(Specification.class), pageableCaptor.capture());
        Pageable pageable = pageableCaptor.getValue();
        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(100);
        assertThat(pageable.getSort().getOrderFor("scheduledAt").getDirection()).isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void updateStatusAndDeleteThrowWhenEntryNotOwned() {
        UUID userId = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();
        when(calendarEntryRepository.findByIdAndUserId(entryId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> calendarEntryService.updateStatus(
                userId,
                entryId,
                new UpdateCalendarStatusRequest(CalendarStatus.PUBLISHED)
        ))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Calendar entry not found");

        assertThatThrownBy(() -> calendarEntryService.deleteEntry(userId, entryId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Calendar entry not found");
    }
}
