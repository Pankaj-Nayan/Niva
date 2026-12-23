package com.niva.backend.medicine.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DoseTakenRepository extends JpaRepository<DoseTaken, UUID> {

	List<DoseTaken> findByReminderIdInAndDueAtBetween(Collection<UUID> reminderIds, Instant from, Instant to);

	boolean existsByReminderIdAndDueAt(UUID reminderId, Instant dueAt);

	List<DoseTaken> findByReminderIdInOrderByDueAt(Collection<UUID> reminderIds);

	@Modifying
	@Query("delete from DoseTaken d where d.reminderId in :reminders")
	void deleteOf(@Param("reminders") Collection<UUID> reminderIds);

}
