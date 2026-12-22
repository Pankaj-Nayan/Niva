package com.niva.backend.appointment.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

	Optional<Appointment> findOneById(UUID id);

	Optional<Appointment> findByIdempotencyKey(String idempotencyKey);

	@Query("select count(a) > 0 from Appointment a where a.doctorId = :doctorId "
			+ "and a.status <> AppointmentStatus.CANCELLED and a.startAt < :end and a.endAt > :start "
			+ "and (:ignored is null or a.id <> :ignored)")
	boolean existsOverlapping(@Param("doctorId") UUID doctorId, @Param("start") Instant start,
			@Param("end") Instant end, @Param("ignored") UUID ignored);

	@Query("select a from Appointment a where a.doctorId = :doctorId and a.status <> AppointmentStatus.CANCELLED "
			+ "and a.startAt < :to and a.endAt > :from")
	List<Appointment> findOccupying(@Param("doctorId") UUID doctorId, @Param("from") Instant from,
			@Param("to") Instant to);

	@Query("select a from Appointment a where a.startAt >= :from and a.startAt < :to "
			+ "and (:doctorId is null or a.doctorId = :doctorId) "
			+ "and (:patientId is null or a.patientId = :patientId) "
			+ "and (:status is null or a.status = :status) order by a.startAt, a.id")
	List<Appointment> search(@Param("from") Instant from, @Param("to") Instant to, @Param("doctorId") UUID doctorId,
			@Param("patientId") UUID patientId, @Param("status") AppointmentStatus status);

	List<Appointment> findByPatientIdOrderByStartAt(UUID patientId);

	@Modifying
	@Query("update Appointment a set a.reason = null, a.cancelReason = null where a.patientId = :patientId")
	void forgetReasons(@Param("patientId") UUID patientId);

	List<Appointment> findByPatientIdAndStatusAndStartAtAfterOrderByStartAt(UUID patientId, AppointmentStatus status,
			Instant after);

	List<Appointment> findByPatientIdAndStatusAndStartAtGreaterThanEqualOrderByStartAt(UUID patientId,
			AppointmentStatus status, Instant from);

	@Query("select a from Appointment a where a.patientId = :patientId "
			+ "and (a.status <> AppointmentStatus.BOOKED or a.startAt < :current) order by a.startAt desc, a.id")
	List<Appointment> findClosed(@Param("patientId") UUID patientId, @Param("current") Instant current, Limit limit);

	/** {@code skip locked}, so several instances never send the same reminder. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select a from Appointment a where a.reminderDueAt <= :now and a.startAt > :now "
			+ "and a.status = AppointmentStatus.BOOKED order by a.reminderDueAt")
	List<Appointment> findReminderDueForUpdate(@Param("now") Instant now, Limit limit);

}
