package com.niva.backend.patient.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.audit.RevealReason;
import com.niva.backend.patient.Relationship;
import com.niva.backend.patient.application.PatientPrivacy;
import com.niva.backend.patient.application.PatientPrivacy.PatientData;
import com.niva.backend.patient.application.PatientService;
import com.niva.backend.patient.application.PatientService.PatientDetails;
import com.niva.backend.patient.domain.Gender;
import com.niva.backend.patient.domain.Patient;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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

	private final PatientPrivacy privacy;

	private final AccessTrail trail;

	PatientController(PatientService patients, PatientPrivacy privacy, AccessTrail trail) {
		this.patients = patients;
		this.privacy = privacy;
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
		return PageResponse.of(found, PatientResponse::masked);
	}

	@Operation(summary = "Get a patient")
	@GetMapping("/{id}")
	PatientResponse get(@PathVariable UUID id) {
		Patient patient = this.patients.get(id);
		this.trail.viewed(AccessedRecord.patient(id));
		return PatientResponse.masked(patient);
	}

	@Operation(summary = "Show a patient's phone numbers and date of birth",
			description = "Staff see them masked elsewhere. Every reveal is written to the access log with its reason.")
	@PostMapping("/{id}/reveal")
	RevealedPatient revealPatient(@PathVariable UUID id, @Valid @RequestBody RevealRequest request) {
		Patient patient = this.patients.get(id);
		this.trail.revealed(AccessedRecord.patient(id), request.reason());
		return new RevealedPatient(patient.getPhone(), patient.contactPhone(), patient.getDateOfBirth());
	}

	@Operation(summary = "Update a patient")
	@PutMapping("/{id}")
	PatientResponse update(@PathVariable UUID id, @Valid @RequestBody PatientRequest request) {
		return PatientResponse.from(this.patients.update(id, request.details()));
	}

	@Operation(summary = "Register a family member",
			description = "A patient without a number of their own, such as a child or an elderly parent, reached through "
					+ "the number of this patient. Needs the consent of this patient. 400 for a patient who is a family "
					+ "member already; 409 when the number reaches too many.")
	@PostMapping("/{id}/family")
	@ResponseStatus(HttpStatus.CREATED)
	PatientResponse addFamilyMember(@PathVariable UUID id, @Valid @RequestBody FamilyMemberRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return PatientResponse.from(this.patients.addFamilyMember(id, request.details(), request.relationship(),
				UUID.fromString(jwt.getSubject())));
	}

	@Operation(summary = "Get a patient's family",
			description = "The patient whose number reaches the family first, then the family members it reaches.")
	@GetMapping("/{id}/family")
	List<PatientResponse> family(@PathVariable UUID id) {
		List<Patient> family = this.patients.family(id);
		this.trail.viewed(family.stream().map(patient -> AccessedRecord.patient(patient.getId())).toList());
		return family.stream().map(PatientResponse::masked).toList();
	}

	@Operation(summary = "Get everything stored about a patient", description = "For a patient who asks for their data: "
			+ "the record, appointments, messages and conversations with the AI receptionist. Hospital admins only.")
	@GetMapping("/{id}/export")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	ResponseEntity<PatientExport> export(@PathVariable UUID id) {
		PatientData data = this.privacy.export(id);
		return ResponseEntity.ok()
			.cacheControl(CacheControl.noStore())
			.body(new PatientExport(PatientResponse.from(data.patient()), data.records()));
	}

	@Operation(summary = "Delete a patient's personal data", description = "Can't be undone. Past appointments stay, "
			+ "without a name or reason. 409 while there are upcoming appointments. Hospital admins only.")
	@PostMapping("/{id}/anonymize")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void anonymize(@PathVariable UUID id) {
		this.privacy.anonymize(id);
	}

	record PatientExport(PatientResponse patient,
			@Schema(description = "Lists by kind: appointments, messages, conversations") Map<String, List<?>> records) {

		@Override
		public String toString() {
			return "PatientExport[***]";
		}

	}

	record PatientRequest(@PersonalData @NotBlank @Size(max = 100) String fullName,
			@Schema(description = "Numbers without country code get the default one. Needed, except for a family member "
					+ "reached through another number; one who gets their own number leaves the family.",
					example = "+919876543210") @PersonalData @Size(max = 30) String phone,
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

	record FamilyMemberRequest(@PersonalData @NotBlank @Size(max = 100) String fullName,
			@NotNull Relationship relationship, @PersonalData @PastOrPresent LocalDate dateOfBirth,
			@PersonalData Gender gender, @Schema(description = "Of messages; without it, the hospital's language") Language language,
			@Schema(description = "The patient agreed that this family member is reached through their number") @NotNull @AssertTrue Boolean consent) {

		PatientDetails details() {
			return new PatientDetails(this.fullName, null, null, this.dateOfBirth, this.gender, null, this.language);
		}

		@Override
		public String toString() {
			return "FamilyMemberRequest[" + this.relationship + "]";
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

	record RevealRequest(@NotNull RevealReason reason) {
	}

	record RevealedPatient(@Schema(description = "Null for a family member") @PersonalData String phone,
			@PersonalData String contactPhone, @PersonalData LocalDate dateOfBirth) {

		@Override
		public String toString() {
			return "RevealedPatient[***]";
		}

	}

	record PatientResponse(UUID id, @PersonalData String fullName,
			@Schema(description = "The patient's own number; null for a family member. Masked unless just entered: "
					+ "only the last four digits") @PersonalData String phone,
			@PersonalData String email,
			@Schema(description = "Null while masked") @PersonalData LocalDate dateOfBirth,
			@Schema(description = "Also while masked") @PersonalData Integer birthYear, @PersonalData Gender gender,
			@PersonalData String notes, Language language,
			@Schema(description = "Where messages go: the patient's own number or their guardian's; masked like phone") @PersonalData String contactPhone,
			@Schema(description = "For a family member: the patient whose number reaches them") UUID guardianId,
			@PersonalData String guardianName, Relationship relationship,
			@Schema(description = "Phone numbers and date of birth are hidden; reveal them with a reason") boolean masked) {

		/** What staff see without revealing anything. */
		static PatientResponse masked(Patient patient) {
			return of(patient, true);
		}

		/** For staff who just entered the details, and for the patient's own copy. */
		static PatientResponse from(Patient patient) {
			return of(patient, false);
		}

		private static PatientResponse of(Patient patient, boolean masked) {
			Patient guardian = patient.getGuardian();
			LocalDate born = patient.getDateOfBirth();
			return new PatientResponse(patient.getId(), patient.getFullName(),
					masked ? Masks.phone(patient.getPhone()) : patient.getPhone(), patient.getEmail(),
					masked ? null : born, (born != null) ? born.getYear() : null, patient.getGender(), patient.getNotes(),
					patient.getLanguage(), masked ? Masks.phone(patient.contactPhone()) : patient.contactPhone(),
					(guardian != null) ? guardian.getId() : null, (guardian != null) ? guardian.getFullName() : null,
					patient.getRelationship(), masked);
		}

		@Override
		public String toString() {
			return "PatientResponse[" + this.id + "]";
		}

	}

}
