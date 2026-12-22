package com.niva.backend.receptionist.application;

import java.util.UUID;

import com.niva.backend.appointment.Appointments;
import com.niva.backend.appointment.Appointments.BookingResult;
import com.niva.backend.appointment.BookingCommand;
import com.niva.backend.shared.web.ConflictException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Bookings by patients themselves. Without a limit, one person could take all free times of a hospital. */
@Component
class PatientBookings {

	static final int MAX_UPCOMING = 5;

	private final Appointments appointments;

	PatientBookings(Appointments appointments) {
		this.appointments = appointments;
	}

	/** Checked after booking, so that repeating the last allowed one still works. An exception undoes it. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public BookingResult book(BookingCommand command) {
		BookingResult result = this.appointments.book(command);
		if (!result.replayed() && upcoming(command.patientId()) > MAX_UPCOMING) {
			throw new ConflictException("There are already " + MAX_UPCOMING
					+ " upcoming appointments for this phone number. Ask the hospital to book more.");
		}
		return result;
	}

	private int upcoming(UUID patientId) {
		return this.appointments.upcomingOf(patientId).size();
	}

}
