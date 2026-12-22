package com.niva.backend.appointment.web;

import java.util.List;
import java.util.UUID;

import com.niva.backend.appointment.Appointments;
import com.niva.backend.appointment.DayQueue;
import com.niva.backend.appointment.QueueTicket;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.web.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/queue")
@PreAuthorize(Access.STAFF)
@Tag(name = "Queue", description = "Tokens of today's patients. Doctors see and call only their own. A token is done "
		+ "when its appointment is completed.")
class QueueController {

	private final DayQueue queue;

	private final Appointments appointments;

	private final DoctorDirectory doctors;

	QueueController(DayQueue queue, Appointments appointments, DoctorDirectory doctors) {
		this.queue = queue;
		this.appointments = appointments;
		this.doctors = doctors;
	}

	@Operation(summary = "List today's tokens", description = "In the order of the appointments. Without cancelled "
			+ "appointments and patients who did not come.")
	@GetMapping
	List<QueueTicket> today(@AuthenticationPrincipal Jwt jwt) {
		return this.queue.today(ownDoctorId(jwt));
	}

	@Operation(summary = "Call the next patient of a doctor",
			description = "The waiting one with the earliest appointment. 409 if nobody is waiting.")
	@PostMapping("/doctors/{doctorId}/next")
	QueueTicket callNext(@PathVariable UUID doctorId, @AuthenticationPrincipal Jwt jwt) {
		requireOwn(doctorId, jwt, "Doctor");
		return this.queue.callNext(doctorId, CurrentUser.from(jwt).id());
	}

	@Operation(summary = "Call a certain patient, or call again", description = "409 if the appointment is not today.")
	@PostMapping("/appointments/{appointmentId}/call")
	QueueTicket call(@PathVariable UUID appointmentId, @AuthenticationPrincipal Jwt jwt) {
		requireOwn(this.appointments.get(appointmentId).doctorId(), jwt, "Appointment");
		return this.queue.call(appointmentId, CurrentUser.from(jwt).id());
	}

	/** What belongs to another doctor looks like something that doesn't exist. */
	private void requireOwn(UUID doctorId, Jwt jwt, String what) {
		UUID ownDoctorId = ownDoctorId(jwt);
		if (ownDoctorId != null && !ownDoctorId.equals(doctorId)) {
			throw new ResourceNotFoundException(what);
		}
	}

	private UUID ownDoctorId(Jwt jwt) {
		CurrentUser user = CurrentUser.from(jwt);
		if (!user.hasRole(Role.DOCTOR)) {
			return null;
		}
		return this.doctors.findByUserId(user.id())
			.map(DoctorInfo::id)
			.orElseThrow(() -> new ResourceNotFoundException("Doctor profile"));
	}

}
