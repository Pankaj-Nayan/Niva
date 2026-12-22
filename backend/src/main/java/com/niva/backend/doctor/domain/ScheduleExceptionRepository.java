package com.niva.backend.doctor.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScheduleExceptionRepository extends JpaRepository<ScheduleException, UUID> {

	@Query("select e from ScheduleException e where e.doctorId = :doctorId and e.startDate <= :to "
			+ "and e.endDate >= :from order by e.startDate, e.startMinute")
	List<ScheduleException> findOverlapping(@Param("doctorId") UUID doctorId, @Param("from") LocalDate from,
			@Param("to") LocalDate to);

	Optional<ScheduleException> findByIdAndDoctorId(UUID id, UUID doctorId);

}
