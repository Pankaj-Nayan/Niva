package com.niva.backend.appointment;

import java.time.Instant;
import java.util.UUID;

/** Something happened to an appointment. Published inside the changing transaction. */
public record AppointmentEvent(Type type, UUID appointmentId, UUID hospitalId, UUID patientId, UUID doctorId,
		Instant startAt) {

	public enum Type {

		BOOKED, RESCHEDULED, CANCELLED, REMINDER_DUE

	}

}
