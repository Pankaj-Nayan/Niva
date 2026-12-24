package com.niva.backend.appointment.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentInfo;
import com.niva.backend.appointment.AppointmentSource;
import com.niva.backend.appointment.AppointmentStatus;
import com.niva.backend.appointment.Appointments;
import com.niva.backend.appointment.Appointments.BookingResult;
import com.niva.backend.appointment.BookingCommand;
import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.department.DepartmentDirectory;
import com.niva.backend.department.DepartmentInfo;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.web.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/appointments")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "Appointments", description = "Receptionists and hospital admins see and manage all appointments of the "
		+ "hospital. Doctors see only their own and can close them.")
class AppointmentController {

	private final Appointments appointments;

	private final DoctorDirectory doctors;

	private final PatientDirectory patients;

	private final DepartmentDirectory departments;

	private final AccessTrail trail;

	AppointmentController(Appointments appointments, DoctorDirectory doctors, PatientDirectory patients,
			DepartmentDirectory departments, AccessTrail trail) {
		this.appointments = appointments;
		this.doctors = doctors;
		this.patients = patients;
		this.departments = departments;
		this.trail = trail;
	}

	@Operation(summary = "Book an appointment", description = "startAt must be the start of a free slot. With an "
			+ "Idempotency-Key, repeating the request returns the first booking with status 200.")
	@PostMapping
	ResponseEntity<AppointmentResponse> book(@Valid @RequestBody BookAppointmentRequest request,
			@RequestHeader(name = "Idempotency-Key", required = false) @Size(max = 100) @Pattern(
					regexp = "[A-Za-z0-9._:-]+") String idempotencyKey,
			@AuthenticationPrincipal Jwt jwt) {
		BookingResult result = this.appointments
			.book(new BookingCommand(request.patientId(), request.doctorId(), request.startAt(), request.reason(),
					AppointmentSource.STAFF, idempotencyKey, CurrentUser.from(jwt).id()));
		return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
			.body(respond(result.appointment()));
	}

	@Operation(summary = "List appointments", description = "Dates are in the hospital's time zone, inclusive, at most "
			+ "62 days. Doctors always get only their own.")
	@GetMapping
	@PreAuthorize(Access.STAFF)
	List<AppointmentResponse> list(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@RequestParam(required = false) UUID doctorId, @RequestParam(required = false) UUID patientId,
			@RequestParam(required = false) AppointmentStatus status, @AuthenticationPrincipal Jwt jwt) {
		UUID ownDoctorId = ownDoctorId(jwt);
		List<AppointmentInfo> found = this.appointments.list(from, to, (ownDoctorId != null) ? ownDoctorId : doctorId,
				patientId, status);
		this.trail.viewed(found.stream()
			.map(appointment -> AccessedRecord.appointment(appointment.id(), appointment.patientId()))
			.toList());
		return respond(found);
	}

	@Operation(summary = "Get an appointment")
	@GetMapping("/{id}")
	@PreAuthorize(Access.STAFF)
	AppointmentResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		AppointmentInfo appointment = requireVisible(id, jwt);
		this.trail.viewed(AccessedRecord.appointment(id, appointment.patientId()));
		return respond(appointment);
	}

	@Operation(summary = "Move an appointment to another free slot of the same doctor")
	@PostMapping("/{id}/reschedule")
	AppointmentResponse reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleRequest request) {
		return respond(this.appointments.reschedule(id, request.startAt()));
	}

	@Operation(summary = "Cancel an appointment", description = "Frees the slot.")
	@PostMapping("/{id}/cancel")
	AppointmentResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request) {
		return respond(this.appointments.cancel(id, request.reason()));
	}

	@Operation(summary = "Mark an appointment as completed", description = "After its start time, or once the patient "
			+ "was called.")
	@PostMapping("/{id}/complete")
	@PreAuthorize(Access.STAFF)
	AppointmentResponse complete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		requireVisible(id, jwt);
		return respond(this.appointments.complete(id));
	}

	@Operation(summary = "Record that the patient did not come", description = "Only after its start time.")
	@PostMapping("/{id}/no-show")
	@PreAuthorize(Access.STAFF)
	AppointmentResponse noShow(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		requireVisible(id, jwt);
		return respond(this.appointments.markNoShow(id));
	}

	/** Another doctor's appointment looks like one that doesn't exist. */
	private AppointmentInfo requireVisible(UUID id, Jwt jwt) {
		AppointmentInfo appointment = this.appointments.get(id);
		UUID ownDoctorId = ownDoctorId(jwt);
		if (ownDoctorId != null && !ownDoctorId.equals(appointment.doctorId())) {
			throw new ResourceNotFoundException("Appointment");
		}
		return appointment;
	}

	/** The caller's doctor profile if the caller is a doctor, otherwise null (no restriction). */
	private UUID ownDoctorId(Jwt jwt) {
		CurrentUser user = CurrentUser.from(jwt);
		if (!user.hasRole(Role.DOCTOR)) {
			return null;
		}
		return this.doctors.findByUserId(user.id())
			.map(DoctorInfo::id)
			.orElseThrow(() -> new ResourceNotFoundException("Doctor profile"));
	}

	private AppointmentResponse respond(AppointmentInfo appointment) {
		return respond(List.of(appointment)).getFirst();
	}

	private List<AppointmentResponse> respond(List<AppointmentInfo> found) {
		Map<UUID, PatientInfo> patientsById = this.patients
			.findAll(found.stream().map(AppointmentInfo::patientId).distinct().toList());
		Map<UUID, DoctorInfo> doctorsById = this.doctors
			.findAll(found.stream().map(AppointmentInfo::doctorId).distinct().toList());
		Map<UUID, DepartmentInfo> departmentsById = this.departments
			.findAll(found.stream().map(AppointmentInfo::departmentId).distinct().toList());
		return found.stream()
			.map(appointment -> AppointmentResponse.from(appointment, patientsById.get(appointment.patientId()),
					doctorsById.get(appointment.doctorId()), departmentsById.get(appointment.departmentId())))
			.toList();
	}

	record BookAppointmentRequest(@NotNull UUID patientId, @NotNull UUID doctorId, @NotNull Instant startAt,
			@Schema(description = "Short reason for the visit") @PersonalData @Size(max = 200) String reason) {

		@Override
		public String toString() {
			return "BookAppointmentRequest[doctor=" + this.doctorId + ", startAt=" + this.startAt + "]";
		}

	}

	record RescheduleRequest(@NotNull Instant startAt) {
	}

	record CancelRequest(@PersonalData @Size(max = 200) String reason) {

		@Override
		public String toString() {
			return "CancelRequest[***]";
		}

	}

	record AppointmentResponse(UUID id, UUID patientId, @PersonalData String patientName,
			@Schema(description = "Masked: only the last four digits; reveal through the patient") @PersonalData String patientPhone,
			UUID doctorId, String doctorName, UUID departmentId,
			String departmentName, Instant startAt, Instant endAt, AppointmentStatus status, AppointmentSource source,
			@PersonalData String reason, @PersonalData String cancelReason) {

		static AppointmentResponse from(AppointmentInfo appointment, PatientInfo patient, DoctorInfo doctor,
				DepartmentInfo department) {
			return new AppointmentResponse(appointment.id(), appointment.patientId(), patient.fullName(),
					Masks.phone(patient.contactPhone()), appointment.doctorId(), doctor.fullName(), appointment.departmentId(),
					department.name(), appointment.startAt(), appointment.endAt(), appointment.status(),
					appointment.source(), appointment.reason(), appointment.cancelReason());
		}

		@Override
		public String toString() {
			return "AppointmentResponse[" + this.id + ", " + this.status + "]";
		}

	}

}
