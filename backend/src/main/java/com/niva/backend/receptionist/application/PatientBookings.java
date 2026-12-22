package com.niva.backend.receptionist.application;

import java.util.UUID;

import com.niva.backend.appointment.Appointments;
import com.niva.backend.appointment.Appointments.BookingResult;
import com.niva.backend.appointment.BookingCommand;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.shared.web.ConflictException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Bookings by patients themselves. Without a limit, one person could take all free times of a hospital. */
@Component
class PatientBookings {

	static final int MAX_UPCOMING = 5;

	private final Appointments appointments;

	private final DoctorDirectory doctors;

	private final PatientDirectory patients;

	PatientBookings(Appointments appointments, DoctorDirectory doctors, PatientDirectory patients) {
		this.appointments = appointments;
		this.doctors = doctors;
		this.patients = patients;
	}

	/** Checked after booking, so that repeating the last allowed one still works. An exception undoes it. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public BookingResult book(BookingCommand command) {
		// One booking of a patient at a time, or several at once could pass the limit. The doctor first, as
		// in every booking: the other order could deadlock with staff who book for the same patient.
		this.doctors.lockForBooking(command.doctorId());
		this.patients.lock(command.patientId());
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
