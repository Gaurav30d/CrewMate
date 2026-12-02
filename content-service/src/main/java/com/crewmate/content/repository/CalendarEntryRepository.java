package com.crewmate.content.repository;

import com.crewmate.content.entity.CalendarEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing {@link CalendarEntry} records scoped to the owning user.
 */
public interface CalendarEntryRepository extends JpaRepository<CalendarEntry, UUID>, JpaSpecificationExecutor<CalendarEntry> {

    Optional<CalendarEntry> findByIdAndUserId(UUID id, UUID userId);
}
