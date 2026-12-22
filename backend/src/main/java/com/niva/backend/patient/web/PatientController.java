package com.niva.backend.patient.web;

import java.time.LocalDate;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.patient.application.PatientService;
import com.niva.backend.patient.application.PatientService.PatientDetails;
import com.niva.backend.patient.domain.Gender;
import com.niva.backend.patient.domain.Patient;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/patients")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "Patients", description = "Patient records of the hospital. Hospital admins and receptionists.")
class PatientController {

	private final PatientService patients;

	private final AccessTrail trail;

	PatientController(PatientService patients, AccessTrail trail) {
		this.patients = patients;
		this.trail = trail;
	}

	@Operation(summary = "Register a patient", description = "409 if the phone number is already registered.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	PatientResponse create(@Valid @RequestBody PatientRequest request) {
		return PatientResponse.from(this.patients.create(request.details()));
	}

	@Operation(summary = "Search by name or phone",
			description = "A POST, so names and phone numbers don't end up in URLs and access logs.")
	@PostMapping("/search")
	PageResponse<PatientResponse> search(@Valid @RequestBody PatientSearchRequest request) {
		Page<Patient> found = this.patients.search(request.query(), (request.page() != null) ? request.page() : 0,
				(request.size() != null) ? request.size() : 20);
		this.trail.viewed(found.stream().map(patient -> AccessedRecord.patient(patient.getId())).toList());
		return PageResponse.of(found, PatientResponse::from);
	}

	@Operation(summary = "Get a patient")
	@GetMapping("/{id}")
	PatientResponse get(@PathVariable UUID id) {
		Patient patient = this.patients.get(id);
		this.trail.viewed(AccessedRecord.patient(id));
		return PatientResponse.from(patient);
	}

	@Operation(summary = "Update a patient")
	@PutMapping("/{id}")
	PatientResponse update(@PathVariable UUID id, @Valid @RequestBody PatientRequest request) {
		return PatientResponse.from(this.patients.update(id, request.details()));
	}

	record PatientRequest(@PersonalData @NotBlank @Size(max = 100) String fullName,
			@Schema(description = "Numbers without country code get the default one", example = "+919876543210") @PersonalData @NotBlank @Size(
					max = 30) String phone,
			@Schema(description = "Used only for appointment messages") @PersonalData @Email @Size(
					max = 320) String email,
			@PersonalData @PastOrPresent LocalDate dateOfBirth, @PersonalData Gender gender,
			@Schema(description = "Administrative notes, not medical information") @PersonalData @Size(
					max = 500) String notes,
			@Schema(description = "Of messages; without it, the hospital's language") Language language) {

		PatientDetails details() {
			return new PatientDetails(this.fullName, this.phone, this.email, this.dateOfBirth, this.gender, this.notes,
					this.language);
		}

		@Override
		public String toString() {
			return "PatientRequest[***]";
		}

	}

	record PatientSearchRequest(
			@Schema(description = "Part of the name or phone; empty lists all") @PersonalData @Size(
					max = 100) String query,
			@Min(0) Integer page, @Min(1) @Max(100) Integer size) {

		@Override
		public String toString() {
			return "PatientSearchRequest[***]";
		}

	}

	record PatientResponse(UUID id, @PersonalData String fullName, @PersonalData String phone,
			@PersonalData String email, @PersonalData LocalDate dateOfBirth, @PersonalData Gender gender,
			@PersonalData String notes, Language language) {

		static PatientResponse from(Patient patient) {
			return new PatientResponse(patient.getId(), patient.getFullName(), patient.getPhone(), patient.getEmail(),
					patient.getDateOfBirth(), patient.getGender(), patient.getNotes(),
					patient.getLanguage());
		}

		@Override
		public String toString() {
			return "PatientResponse[" + this.id + "]";
		}

	}

}
