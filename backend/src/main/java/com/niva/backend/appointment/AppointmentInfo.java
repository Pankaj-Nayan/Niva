package com.niva.backend.appointment;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.shared.privacy.PersonalData;

public record AppointmentInfo(UUID id, UUID patientId, UUID doctorId, UUID departmentId, Instant startAt,
		Instant endAt, AppointmentStatus status, AppointmentSource source, @PersonalData String reason,
		@PersonalData String cancelReason) {

	@Override
	public String toString() {
		return "AppointmentInfo[" + this.id + ", " + this.status + "]";
	}

}
