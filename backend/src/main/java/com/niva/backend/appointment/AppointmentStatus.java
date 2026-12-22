package com.niva.backend.appointment;

/** {@code BOOKED} is the only state that can change; the others are final. */
public enum AppointmentStatus {

	BOOKED, CANCELLED, COMPLETED, NO_SHOW;

	public boolean canBecome(AppointmentStatus next) {
		return this == BOOKED && next != BOOKED;
	}

}
