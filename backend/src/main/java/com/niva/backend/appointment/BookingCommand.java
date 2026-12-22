package com.niva.backend.appointment;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.shared.privacy.PersonalData;

/**
 * @param idempotencyKey repeating a request with the same key returns the first result; optional
 * @param bookedBy the staff user, or null for the AI receptionist
 */
public record BookingCommand(UUID patientId, UUID doctorId, Instant startAt, @PersonalData String reason,
		AppointmentSource source, String idempotencyKey, UUID bookedBy) {

	@Override
	public String toString() {
		return "BookingCommand[doctor=" + this.doctorId + ", startAt=" + this.startAt + "]";
	}

}
