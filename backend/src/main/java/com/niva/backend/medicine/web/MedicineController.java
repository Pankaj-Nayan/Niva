package com.niva.backend.medicine.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.audit.StaffNames;
import com.niva.backend.medicine.MedicineReminders;
import com.niva.backend.medicine.MedicineReminders.Dose;
import com.niva.backend.medicine.MedicineReminders.NewReminder;
import com.niva.backend.medicine.MedicineReminders.Reminder;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.patient.Relationship;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.web.InvalidRequestException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a doctor or nurse told a patient to take and when, entered by them. Patients see them in My Care and mark
 * doses as taken. Doctors and nurses only; the AI receptionist never sees them. Dates and times of day are in the
 * hospital's time zone.
 */
@RestController
@RequestMapping("/api/v1/medicine-reminders")
@PreAuthorize(Access.MEDICINE)
@Tag(name = "Medicine reminders")
class MedicineController {

	private final MedicineReminders reminders;

	private final PatientDirectory patients;

	private final StaffNames names;

	private final AccessTrail trail;

	MedicineController(MedicineReminders reminders, PatientDirectory patients, StaffNames names, AccessTrail trail) {
		this.reminders = reminders;
		this.patients = patients;
		this.names = names;
		this.trail = trail;
	}

	@Operation(summary = "Find a patient by phone number",
			description = "The patient registered with the number, then the family members it reaches. A POST, so "
					+ "phone numbers don't end up in URLs and access logs.")
	@PostMapping("/patients/lookup")
	List<PatientChoice> lookUpPatient(@Valid @RequestBody LookupRequest request) {
		List<PatientInfo> family = this.patients.familyByPhone(request.phone())
			.map(PatientDirectory.Family::members)
			.orElse(List.of());
		this.trail.viewed(family.stream().map(patient -> AccessedRecord.patient(patient.id())).toList());
		return family.stream().map(PatientChoice::from).toList();
	}

	@Operation(summary = "List a patient's reminders", description = "The latest first, with the doses of the past week.")
	@GetMapping
	List<ReminderResponse> reminders(@RequestParam UUID patientId) {
		List<Reminder> found = this.reminders.ofPatient(patientId);
		this.trail.viewed(AccessedRecord.patient(patientId));
		return respond(found);
	}

	@Operation(summary = "Add a reminder", description = "From today or later, for at most 366 days, 1 to 6 times a "
			+ "day. 409 if the patient has 20 running already.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	ReminderResponse addReminder(@Valid @RequestBody ReminderRequest request, @AuthenticationPrincipal Jwt jwt) {
		return respond(List.of(this.reminders.add(request.reminder(), UUID.fromString(jwt.getSubject())))).getFirst();
	}

	@Operation(summary = "Stop a reminder", description = "No doses from now on. It stays in the patient's history.")
	@PostMapping("/{id}/stop")
	ReminderResponse stopReminder(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return respond(List.of(this.reminders.stop(id, UUID.fromString(jwt.getSubject())))).getFirst();
	}

	private List<ReminderResponse> respond(List<Reminder> found) {
		Set<UUID> staff = new HashSet<>();
		found.forEach(reminder -> staff.add(reminder.createdBy()));
		Map<UUID, String> named = this.names.namesOf(staff);
		return found.stream().map(reminder -> ReminderResponse.from(reminder, named.get(reminder.createdBy()))).toList();
	}

	record LookupRequest(@PersonalData @NotBlank @Size(max = 30) String phone) {

		@Override
		public String toString() {
			return "LookupRequest[***]";
		}

	}

	record PatientChoice(UUID id, @PersonalData String fullName,
			@Schema(description = "Null for the patient registered with the number") Relationship relationship) {

		static PatientChoice from(PatientInfo patient) {
			return new PatientChoice(patient.id(), patient.fullName(), patient.relationship());
		}

		@Override
		public String toString() {
			return "PatientChoice[" + this.id + "]";
		}

	}

	record ReminderRequest(@NotNull UUID patientId,
			@Schema(description = "Name and strength, as prescribed") @PersonalData @NotBlank @Size(max = 100) String medicine,
			@Schema(description = "As the doctor gave them, such as \"1 tablet after breakfast\"") @PersonalData @Size(
					max = 300) String instructions,
			@Schema(description = "1 to 6 times of the day, such as 08:00") @NotNull List<String> times,
			@NotNull LocalDate startDate, @NotNull LocalDate endDate) {

		NewReminder reminder() {
			List<LocalTime> parsed;
			try {
				parsed = this.times.stream().map(time -> LocalTime.parse(time).truncatedTo(ChronoUnit.MINUTES)).toList();
			}
			catch (DateTimeParseException | NullPointerException ex) {
				throw new InvalidRequestException("Give times of the day such as 08:00");
			}
			return new NewReminder(this.patientId, this.medicine, this.instructions, parsed, this.startDate,
					this.endDate);
		}

		@Override
		public String toString() {
			return "ReminderRequest[" + this.patientId + "]";
		}

	}

	record ReminderResponse(UUID id, UUID patientId, @PersonalData String medicine, @PersonalData String instructions,
			@Schema(description = "Times of the day, such as 08:00") List<String> times, LocalDate startDate,
			LocalDate endDate, boolean stopped, String createdByName,
			Instant createdAt, List<DoseResponse> doses) {

		static ReminderResponse from(Reminder reminder, String createdByName) {
			return new ReminderResponse(reminder.id(), reminder.patientId(), reminder.medicine(), reminder.instructions(),
					reminder.times().stream().map(LocalTime::toString).toList(), reminder.startDate(), reminder.endDate(),
					reminder.stopped(), createdByName,
					reminder.createdAt(), reminder.doses().stream().map(DoseResponse::from).toList());
		}

		@Override
		public String toString() {
			return "ReminderResponse[" + this.id + "]";
		}

	}

	record DoseResponse(Instant dueAt, @Schema(description = "Null while not marked as taken") Instant takenAt) {

		static DoseResponse from(Dose dose) {
			return new DoseResponse(dose.dueAt(), dose.takenAt());
		}

	}

}
