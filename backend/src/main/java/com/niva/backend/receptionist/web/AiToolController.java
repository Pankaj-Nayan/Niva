package com.niva.backend.receptionist.web;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentInfo;
import com.niva.backend.appointment.Appointments.BookingResult;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.patient.PatientDirectory.FindOrCreateResult;
import com.niva.backend.receptionist.application.AuditedTools.ToolCaller;
import com.niva.backend.receptionist.application.ReceptionistTools;
import com.niva.backend.receptionist.web.AiToolDtos.AppointmentTool;
import com.niva.backend.receptionist.web.AiToolDtos.BookToolRequest;
import com.niva.backend.receptionist.web.AiToolDtos.CallbackTool;
import com.niva.backend.receptionist.web.AiToolDtos.CallbackToolRequest;
import com.niva.backend.receptionist.web.AiToolDtos.CancelToolRequest;
import com.niva.backend.receptionist.web.AiToolDtos.DepartmentTool;
import com.niva.backend.receptionist.web.AiToolDtos.DoctorTool;
import com.niva.backend.receptionist.web.AiToolDtos.FindAppointmentsRequest;
import com.niva.backend.receptionist.web.AiToolDtos.AddFamilyMemberRequest;
import com.niva.backend.receptionist.web.AiToolDtos.FamilyMemberTool;
import com.niva.backend.receptionist.web.AiToolDtos.FindOrCreatePatientRequest;
import com.niva.backend.receptionist.web.AiToolDtos.HospitalTool;
import com.niva.backend.receptionist.web.AiToolDtos.InformationTitleTool;
import com.niva.backend.receptionist.web.AiToolDtos.InformationTool;
import com.niva.backend.receptionist.web.AiToolDtos.PatientTool;
import com.niva.backend.receptionist.web.AiToolDtos.RescheduleToolRequest;
import com.niva.backend.receptionist.web.AiToolDtos.SlotTool;
import com.niva.backend.shared.security.ServiceTokens;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Guarded by its own security filter chain, see {@code SecurityConfig}. */
@RestController
@RequestMapping("/api/v1/ai-tools")
@Tag(name = "AI tools", description = "For AI services only: needs a service token (audience niva-ai-tools, scope "
		+ "ai-tools); user tokens are rejected. Every call is audited and rate limited per hospital.")
class AiToolController {

	private final ReceptionistTools tools;

	private final HospitalDirectory hospitals;

	private final Clock clock;

	AiToolController(ReceptionistTools tools, HospitalDirectory hospitals, Clock clock) {
		this.tools = tools;
		this.hospitals = hospitals;
		this.clock = clock;
	}

	@Operation(summary = "Hospital name, time zone and today's date")
	@GetMapping("/hospital")
	HospitalTool hospital(@AuthenticationPrincipal Jwt jwt) {
		return HospitalTool.from(this.tools.hospital(caller(jwt)), this.clock.instant());
	}

	@Operation(summary = "Titles of the texts that may be used to answer questions about the hospital")
	@GetMapping("/information")
	List<InformationTitleTool> information(@AuthenticationPrincipal Jwt jwt) {
		return this.tools.information(caller(jwt)).stream().map(InformationTitleTool::from).toList();
	}

	@Operation(summary = "One of these texts")
	@GetMapping("/information/{id}")
	InformationTool informationText(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return InformationTool.from(this.tools.informationText(caller(jwt), id));
	}

	@Operation(summary = "Ask staff to call back about a question no text answers",
			description = "Repeating a question that is still open returns the same task. 409 after 5 open ones.")
	@PostMapping("/callbacks")
	CallbackTool requestCallback(@Valid @RequestBody CallbackToolRequest request, @AuthenticationPrincipal Jwt jwt) {
		return new CallbackTool(this.tools.requestCallback(caller(jwt), request.question()).getId());
	}

	@Operation(summary = "Find departments")
	@GetMapping("/departments")
	List<DepartmentTool> departments(@RequestParam(required = false) @Size(max = 100) String query,
			@AuthenticationPrincipal Jwt jwt) {
		return this.tools.departments(caller(jwt), query).stream().map(DepartmentTool::from).toList();
	}

	@Operation(summary = "Find doctors by department, name or specialization")
	@GetMapping("/doctors")
	List<DoctorTool> doctors(@RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) @Size(max = 100) String query, @AuthenticationPrincipal Jwt jwt) {
		return this.tools.doctors(caller(jwt), departmentId, query).stream().map(DoctorTool::from).toList();
	}

	@Operation(summary = "Free slots of a doctor", description = "At most 31 days and 40 slots.")
	@GetMapping("/doctors/{doctorId}/slots")
	List<SlotTool> slots(@PathVariable UUID doctorId, @RequestParam LocalDate from, @RequestParam LocalDate to,
			@AuthenticationPrincipal Jwt jwt) {
		ZoneId zone = zone();
		return this.tools.slots(caller(jwt), doctorId, from, to).stream().map(slot -> SlotTool.from(slot, zone)).toList();
	}

	@Operation(summary = "Find a patient by phone, or register a new one",
			description = "With the family members the number reaches: book for one of them with their id.")
	@PostMapping("/patients/find-or-create")
	PatientTool findOrCreatePatient(@Valid @RequestBody FindOrCreatePatientRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		ToolCaller caller = caller(jwt);
		FindOrCreateResult result = this.tools.findOrCreatePatient(caller, request.fullName(), request.phone());
		return PatientTool.from(result, this.tools.family(caller, request.phone()).orElse(null));
	}

	@Operation(summary = "Register a family member reached through a registered number",
			description = "Only after the holder of the number agreed. 400 if nobody is registered with the number; "
					+ "409 when it reaches too many.")
	@PostMapping("/patients/family")
	@ResponseStatus(HttpStatus.CREATED)
	FamilyMemberTool registerFamilyMember(@Valid @RequestBody AddFamilyMemberRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return FamilyMemberTool.from(
				this.tools.addFamilyMember(caller(jwt), request.phone(), request.fullName(), request.relationship()));
	}

	@Operation(summary = "Upcoming appointments booked with a phone number")
	@PostMapping("/appointments/search")
	List<AppointmentTool> appointments(@Valid @RequestBody FindAppointmentsRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return respond(this.tools.upcomingAppointments(caller(jwt), request.phone()));
	}

	@Operation(summary = "Book an appointment", description = "Repeating a request with the same key books only once.")
	@PostMapping("/appointments")
	ResponseEntity<AppointmentTool> book(@Valid @RequestBody BookToolRequest request,
			@RequestHeader("Idempotency-Key") @Size(max = 100) @Pattern(
					regexp = "[A-Za-z0-9._:-]+") String idempotencyKey,
			@AuthenticationPrincipal Jwt jwt) {
		BookingResult result = this.tools.book(caller(jwt), request.patientId(), request.doctorId(), request.startAt(),
				request.reason(), idempotencyKey);
		return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
			.body(respond(List.of(result.appointment())).getFirst());
	}

	@Operation(summary = "Move an appointment", description = "404 unless it was booked with this phone number.")
	@PostMapping("/appointments/{id}/reschedule")
	AppointmentTool reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleToolRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return respond(List.of(this.tools.reschedule(caller(jwt), id, request.phone(), request.startAt()))).getFirst();
	}

	@Operation(summary = "Cancel an appointment", description = "404 unless it was booked with this phone number.")
	@PostMapping("/appointments/{id}/cancel")
	AppointmentTool cancel(@PathVariable UUID id, @Valid @RequestBody CancelToolRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return respond(List.of(this.tools.cancel(caller(jwt), id, request.phone(), request.reason()))).getFirst();
	}

	private List<AppointmentTool> respond(List<AppointmentInfo> found) {
		ZoneId zone = zone();
		Map<UUID, DoctorInfo> doctors = this.tools.doctorsOf(found);
		return found.stream()
			.map(appointment -> AppointmentTool.from(appointment, doctors.get(appointment.doctorId()), zone))
			.toList();
	}

	private ZoneId zone() {
		return this.hospitals.current().timeZone();
	}

	private static ToolCaller caller(Jwt jwt) {
		return new ToolCaller(jwt.getSubject(), UUID.fromString(jwt.getClaimAsString(ServiceTokens.SESSION_ID)));
	}

}
