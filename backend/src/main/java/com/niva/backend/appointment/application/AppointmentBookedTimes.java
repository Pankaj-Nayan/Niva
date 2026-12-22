package com.niva.backend.appointment.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.appointment.domain.AppointmentRepository;
import com.niva.backend.doctor.BookedTimes;
import com.niva.backend.doctor.Slot;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class AppointmentBookedTimes implements BookedTimes {

	private final AppointmentRepository appointments;

	AppointmentBookedTimes(AppointmentRepository appointments) {
		this.appointments = appointments;
	}

	@Override
	@Transactional(readOnly = true)
	public List<Slot> between(UUID doctorId, Instant from, Instant to) {
		return this.appointments.findOccupying(doctorId, from, to)
			.stream()
			.map(appointment -> new Slot(appointment.getStartAt(), appointment.getEndAt()))
			.toList();
	}

}
