package com.niva.backend.doctor.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.niva.backend.doctor.DoctorAvailability;
import com.niva.backend.doctor.application.DoctorService;
import com.niva.backend.doctor.web.DoctorDtos.CreateDoctorRequest;
import com.niva.backend.doctor.web.DoctorDtos.CreateExceptionRequest;
import com.niva.backend.doctor.web.DoctorDtos.DoctorResponse;
import com.niva.backend.doctor.web.DoctorDtos.ExceptionResponse;
import com.niva.backend.doctor.web.DoctorDtos.ReplaceAvailabilityRequest;
import com.niva.backend.doctor.web.DoctorDtos.SlotResponse;
import com.niva.backend.doctor.web.DoctorDtos.UpdateDoctorRequest;
import com.niva.backend.doctor.web.DoctorDtos.WorkingHoursDto;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/doctors")
@PreAuthorize(Access.HOSPITAL_ADMIN)
@Tag(name = "Doctors", description = "Profiles, working hours and bookable slots. All staff can read; hospital admins "
		+ "manage. Dates and times of day are in the hospital's time zone.")
class DoctorController {

	private final DoctorService doctors;

	private final DoctorAvailability availability;

	DoctorController(DoctorService doctors, DoctorAvailability availability) {
		this.doctors = doctors;
		this.availability = availability;
	}

	@Operation(summary = "List doctors")
	@GetMapping
	@PreAuthorize(Access.STAFF)
	List<DoctorResponse> list(@RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) Boolean active) {
		return this.doctors.search(departmentId, active).stream().map(DoctorResponse::from).toList();
	}

	@Operation(summary = "Get the caller's own doctor profile")
	@GetMapping("/me")
	@PreAuthorize(Access.DOCTOR)
	DoctorResponse me(@AuthenticationPrincipal Jwt jwt) {
		return DoctorResponse.from(this.doctors.getByUser(CurrentUser.from(jwt).id()));
	}

	@Operation(summary = "Get a doctor")
	@GetMapping("/{id}")
	@PreAuthorize(Access.STAFF)
	DoctorResponse get(@PathVariable UUID id) {
		return DoctorResponse.from(this.doctors.get(id));
	}

	@Operation(summary = "Create a doctor profile")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	DoctorResponse create(@Valid @RequestBody CreateDoctorRequest request) {
		return DoctorResponse.from(this.doctors.create(request.details()));
	}

	@Operation(summary = "Update, activate or deactivate a doctor")
	@PutMapping("/{id}")
	DoctorResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDoctorRequest request) {
		return DoctorResponse.from(this.doctors.update(id, request.details(), request.active()));
	}

	@Operation(summary = "Delete a doctor without appointments")
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id) {
		this.doctors.delete(id);
	}

	@Operation(summary = "Get weekly working hours")
	@GetMapping("/{id}/availability")
	@PreAuthorize(Access.STAFF)
	List<WorkingHoursDto> availability(@PathVariable UUID id) {
		return this.doctors.availability(id).stream().map(WorkingHoursDto::from).toList();
	}

	@Operation(summary = "Replace weekly working hours", description = "Existing appointments are not changed.")
	@PutMapping("/{id}/availability")
	List<WorkingHoursDto> replaceAvailability(@PathVariable UUID id,
			@Valid @RequestBody ReplaceAvailabilityRequest request) {
		return this.doctors
			.replaceAvailability(id, request.workingHours().stream().map(WorkingHoursDto::toWorkingHours).toList())
			.stream()
			.map(WorkingHoursDto::from)
			.toList();
	}

	@Operation(summary = "List time off and extra hours in a date range")
	@GetMapping("/{id}/exceptions")
	@PreAuthorize(Access.STAFF)
	List<ExceptionResponse> exceptions(@PathVariable UUID id, @RequestParam LocalDate from,
			@RequestParam LocalDate to) {
		return this.doctors.exceptions(id, from, to).stream().map(ExceptionResponse::from).toList();
	}

	@Operation(summary = "Add time off or extra hours", description = "Existing appointments are not changed.")
	@PostMapping("/{id}/exceptions")
	@ResponseStatus(HttpStatus.CREATED)
	ExceptionResponse addException(@PathVariable UUID id, @Valid @RequestBody CreateExceptionRequest request) {
		return ExceptionResponse.from(this.doctors.addException(id, request.kind(), request.startDate(),
				request.endDate(), request.startTime(), request.endTime(), request.reason()));
	}

	@Operation(summary = "Remove time off or extra hours")
	@DeleteMapping("/{id}/exceptions/{exceptionId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeException(@PathVariable UUID id, @PathVariable UUID exceptionId) {
		this.doctors.removeException(id, exceptionId);
	}

	@Operation(summary = "List free slots", description = "Future slots that aren't booked, for at most 31 days.")
	@GetMapping("/{id}/slots")
	@PreAuthorize(Access.STAFF)
	List<SlotResponse> slots(@PathVariable UUID id, @RequestParam LocalDate from, @RequestParam LocalDate to) {
		return this.availability.freeSlots(id, from, to).stream().map(SlotResponse::from).toList();
	}

}
