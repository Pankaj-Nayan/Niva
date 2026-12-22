package com.niva.backend.appointment.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentSource;
import com.niva.backend.appointment.AppointmentStatus;
import com.niva.backend.appointment.domain.AppointmentRepository;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.web.ConflictException;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(1)
class PatientAppointmentData implements PatientDataSource {

	private final AppointmentRepository appointments;

	private final DoctorDirectory doctors;

	private final Clock clock;

	PatientAppointmentData(AppointmentRepository appointments, DoctorDirectory doctors, Clock clock) {
		this.appointments = appointments;
		this.doctors = doctors;
		this.clock = clock;
	}

	@Override
	public String name() {
		return "appointments";
	}

	@Override
	public List<ExportedAppointment> export(PatientInfo patient) {
		var found = this.appointments.findByPatientIdOrderByStartAt(patient.id());
		Map<UUID, DoctorInfo> doctorsById = this.doctors
			.findAll(found.stream().map(appointment -> appointment.getDoctorId()).distinct().toList());
		return found.stream()
			.map(appointment -> new ExportedAppointment(appointment.getStartAt(),
					doctorsById.get(appointment.getDoctorId()).fullName(), appointment.getStatus(),
					appointment.getSource(), appointment.getReason(), appointment.getCancelReason(),
					appointment.getCreatedAt()))
			.toList();
	}

	@Override
	public void erase(PatientInfo patient) {
		if (!this.appointments
			.findByPatientIdAndStatusAndStartAtAfterOrderByStartAt(patient.id(), AppointmentStatus.BOOKED,
					this.clock.instant())
			.isEmpty()) {
			throw new ConflictException("The patient has upcoming appointments. Cancel them first.");
		}
		this.appointments.forgetReasons(patient.id());
	}

	record ExportedAppointment(Instant startAt, String doctor, AppointmentStatus status, AppointmentSource source,
			@PersonalData String reason, @PersonalData String cancelReason, Instant bookedAt) {

		@Override
		public String toString() {
			return "ExportedAppointment[***]";
		}

	}

}
