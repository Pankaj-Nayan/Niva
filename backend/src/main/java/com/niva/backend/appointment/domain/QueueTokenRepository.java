package com.niva.backend.appointment.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface QueueTokenRepository extends JpaRepository<QueueToken, UUID> {

	List<QueueToken> findByDay(LocalDate day);

	List<QueueToken> findByDoctorIdAndDay(UUID doctorId, LocalDate day);

	Optional<QueueToken> findByAppointmentId(UUID appointmentId);

}
