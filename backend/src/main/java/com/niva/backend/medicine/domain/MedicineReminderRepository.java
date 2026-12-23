package com.niva.backend.medicine.domain;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MedicineReminderRepository extends JpaRepository<MedicineReminder, UUID> {

	Optional<MedicineReminder> findOneById(UUID id);

	List<MedicineReminder> findByPatientIdOrderByCreatedAtDesc(UUID patientId);

	/** Not stopped and not over before {@code from}. */
	@Query("select r from MedicineReminder r where r.patientId in :patients and r.stoppedAt is null "
			+ "and r.endDate >= :from order by r.startDate, r.createdAt")
	List<MedicineReminder> findCurrent(@Param("patients") Collection<UUID> patientIds, @Param("from") LocalDate from);

	@Query("select count(r) from MedicineReminder r where r.patientId = :patient and r.stoppedAt is null "
			+ "and r.endDate >= :from")
	long countCurrent(@Param("patient") UUID patientId, @Param("from") LocalDate from);

	@Modifying
	@Query("delete from MedicineReminder r where r.patientId = :patient")
	void deleteOf(@Param("patient") UUID patientId);

}
