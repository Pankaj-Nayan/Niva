package com.niva.backend.medicine.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.niva.backend.medicine.domain.DoseTaken;
import com.niva.backend.medicine.domain.DoseTakenRepository;
import com.niva.backend.medicine.domain.MedicineReminder;
import com.niva.backend.medicine.domain.MedicineReminderRepository;
import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.shared.privacy.PersonalData;

import org.springframework.stereotype.Component;

/** A patient's medicine reminders and the doses they marked, for requests to get or delete their data. */
@Component
class MedicineData implements PatientDataSource {

	private final MedicineReminderRepository reminders;

	private final DoseTakenRepository doses;

	MedicineData(MedicineReminderRepository reminders, DoseTakenRepository doses) {
		this.reminders = reminders;
		this.doses = doses;
	}

	@Override
	public String name() {
		return "medicines";
	}

	@Override
	public List<ExportedReminder> export(PatientInfo patient) {
		List<MedicineReminder> found = this.reminders.findByPatientIdOrderByCreatedAtDesc(patient.id());
		Map<UUID, List<Instant>> taken = this.doses
			.findByReminderIdInOrderByDueAt(found.stream().map(MedicineReminder::getId).toList())
			.stream()
			.collect(Collectors.groupingBy(DoseTaken::getReminderId,
					Collectors.mapping(DoseTaken::getDueAt, Collectors.toList())));
		return found.stream()
			.map(reminder -> new ExportedReminder(reminder.getMedicine(), reminder.getInstructions(),
					reminder.getTimesOfDay(), reminder.getStartDate(), reminder.getEndDate(), reminder.getStoppedAt(),
					taken.getOrDefault(reminder.getId(), List.of())))
			.toList();
	}

	@Override
	public void erase(PatientInfo patient) {
		List<UUID> ids = this.reminders.findByPatientIdOrderByCreatedAtDesc(patient.id())
			.stream()
			.map(MedicineReminder::getId)
			.toList();
		if (!ids.isEmpty()) {
			this.doses.deleteOf(ids);
			this.reminders.deleteOf(patient.id());
		}
	}

	record ExportedReminder(@PersonalData String medicine, @PersonalData String instructions, String timesOfDay,
			LocalDate startDate, LocalDate endDate, Instant stoppedAt, List<Instant> dosesTaken) {

		@Override
		public String toString() {
			return "ExportedReminder[***]";
		}

	}

}
