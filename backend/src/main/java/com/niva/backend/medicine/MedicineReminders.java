package com.niva.backend.medicine;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.niva.backend.audit.AccessAction;
import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.medicine.domain.DoseTaken;
import com.niva.backend.medicine.domain.DoseTakenRepository;
import com.niva.backend.medicine.domain.MedicineReminder;
import com.niva.backend.medicine.domain.MedicineReminderRepository;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reminders of the current hospital. Staff enter and stop them; patients see those of their family and mark
 * doses as taken. Dates and times of day are in the hospital's time zone.
 */
@Service
@Transactional(readOnly = true)
public class MedicineReminders {

	/** Reminders of one patient that run at the same time. */
	public static final int MAX_CURRENT = 20;

	public static final int MAX_TIMES_A_DAY = 6;

	public static final int MAX_DAYS = 366;

	/** Doses staff see, back from now. */
	private static final Duration HISTORY = Duration.ofDays(7);

	/** How early a dose can be marked as taken. */
	private static final Duration EARLY = Duration.ofHours(1);

	/** How late: the day before is still remembered. */
	private static final Duration LATE = Duration.ofDays(2);

	private final MedicineReminderRepository reminders;

	private final DoseTakenRepository doses;

	private final PatientDirectory patients;

	private final HospitalDirectory hospitals;

	private final AccessTrail trail;

	private final Clock clock;

	MedicineReminders(MedicineReminderRepository reminders, DoseTakenRepository doses, PatientDirectory patients,
			HospitalDirectory hospitals, AccessTrail trail, Clock clock) {
		this.reminders = reminders;
		this.doses = doses;
		this.patients = patients;
		this.hospitals = hospitals;
		this.trail = trail;
		this.clock = clock;
	}

	/**
	 * All of a patient's reminders, the latest first, with the doses of the past week. For staff: the caller
	 * records the view, outside this read-only transaction.
	 */
	public List<Reminder> ofPatient(UUID patientId) {
		requirePatient(patientId);
		Instant now = this.clock.instant();
		return withDoses(this.reminders.findByPatientIdOrderByCreatedAtDesc(patientId), now.minus(HISTORY), now);
	}

	@Transactional
	public Reminder add(NewReminder reminder, UUID staffId) {
		requirePatient(reminder.patientId());
		ZoneId zone = zone();
		LocalDate today = LocalDate.now(this.clock.withZone(zone));
		if (reminder.times().isEmpty() || reminder.times().size() > MAX_TIMES_A_DAY) {
			throw new InvalidRequestException("Give from 1 to " + MAX_TIMES_A_DAY + " times of the day");
		}
		if (reminder.startDate().isBefore(today) || reminder.endDate().isBefore(reminder.startDate())
				|| ChronoUnit.DAYS.between(reminder.startDate(), reminder.endDate()) >= MAX_DAYS) {
			throw new InvalidRequestException(
					"The reminder runs from today or later, for at most " + MAX_DAYS + " days");
		}
		if (this.reminders.countCurrent(reminder.patientId(), today) >= MAX_CURRENT) {
			throw new ConflictException("The patient has " + MAX_CURRENT + " reminders already. Stop one first.");
		}
		MedicineReminder created = this.reminders.save(MedicineReminder.create(reminder.patientId(),
				reminder.medicine(), reminder.instructions(), reminder.times(), reminder.startDate(),
				reminder.endDate(), staffId, this.clock.instant()));
		this.trail.changed(AccessAction.CHANGED, AccessedRecord.patient(reminder.patientId()));
		return Reminder.of(created, List.of());
	}

	/** No doses from now on. Repeating it changes nothing. */
	@Transactional
	public Reminder stop(UUID id, UUID staffId) {
		MedicineReminder reminder = this.reminders.findOneById(id)
			.orElseThrow(() -> new ResourceNotFoundException("Reminder"));
		reminder.stop(staffId, this.clock.instant());
		this.trail.changed(AccessAction.CHANGED, AccessedRecord.patient(reminder.getPatientId()));
		return Reminder.of(reminder, List.of());
	}

	/** Today's reminders of these patients, with today's doses. For the patients themselves. */
	public Today today(Collection<UUID> patientIds) {
		ZoneId zone = zone();
		LocalDate today = LocalDate.now(this.clock.withZone(zone));
		List<MedicineReminder> current = this.reminders.findCurrent(patientIds, today)
			.stream()
			.filter(reminder -> reminder.isActiveOn(today))
			.toList();
		Instant start = today.atStartOfDay(zone).toInstant();
		return new Today(zone, withDoses(current, start, start.plus(Duration.ofDays(1)), today));
	}

	/** Marks a dose of a reminder of these patients as taken. Repeating it changes nothing. */
	@Transactional
	public void taken(UUID reminderId, Collection<UUID> patientIds, Instant dueAt) {
		MedicineReminder reminder = this.reminders.findOneById(reminderId)
			.filter(found -> patientIds.contains(found.getPatientId()))
			.orElseThrow(() -> new ResourceNotFoundException("Reminder"));
		ZoneId zone = zone();
		if (!reminder.dosesOn(LocalDate.ofInstant(dueAt, zone), zone).contains(dueAt)) {
			throw new InvalidRequestException("There is no such dose");
		}
		Instant now = this.clock.instant();
		if (dueAt.isAfter(now.plus(EARLY)) || dueAt.isBefore(now.minus(LATE))) {
			throw new ConflictException("Only doses of today and yesterday can be marked, at most an hour early");
		}
		if (!this.doses.existsByReminderIdAndDueAt(reminderId, dueAt)) {
			this.doses.save(DoseTaken.of(reminderId, dueAt, now));
		}
	}

	private List<Reminder> withDoses(List<MedicineReminder> found, Instant from, Instant to) {
		return withDoses(found, from, to, null);
	}

	/** @param day only the doses of this day; null: of every day between the instants */
	private List<Reminder> withDoses(List<MedicineReminder> found, Instant from, Instant to, LocalDate day) {
		if (found.isEmpty()) {
			return List.of();
		}
		ZoneId zone = zone();
		Map<UUID, Map<Instant, Instant>> taken = this.doses
			.findByReminderIdInAndDueAtBetween(found.stream().map(MedicineReminder::getId).toList(), from, to)
			.stream()
			.collect(Collectors.groupingBy(DoseTaken::getReminderId,
					Collectors.toMap(DoseTaken::getDueAt, DoseTaken::getTakenAt)));
		return found.stream().map(reminder -> {
			Map<Instant, Instant> mine = taken.getOrDefault(reminder.getId(), Map.of());
			List<LocalDate> days = (day != null) ? List.of(day)
					: LocalDate.ofInstant(from, zone).datesUntil(LocalDate.ofInstant(to, zone).plusDays(1)).toList();
			List<Dose> doses = days.stream()
				.flatMap(one -> reminder.dosesOn(one, zone).stream())
				.filter(due -> !due.isBefore(from) && !due.isAfter(to))
				.map(due -> new Dose(due, mine.get(due)))
				.toList();
			return Reminder.of(reminder, doses);
		}).toList();
	}

	private void requirePatient(UUID patientId) {
		this.patients.find(patientId)
			.filter(patient -> !patient.anonymized())
			.orElseThrow(() -> new ResourceNotFoundException("Patient"));
	}

	private ZoneId zone() {
		return this.hospitals.current().timeZone();
	}

	public record NewReminder(UUID patientId, @PersonalData String medicine, @PersonalData String instructions,
			List<LocalTime> times, LocalDate startDate, LocalDate endDate) {

		@Override
		public String toString() {
			return "NewReminder[" + this.patientId + "]";
		}

	}

	/**
	 * @param doses due in the period asked for, the earliest first
	 * @param createdBy the member of staff who entered it
	 */
	public record Reminder(UUID id, UUID patientId, @PersonalData String medicine, @PersonalData String instructions,
			List<LocalTime> times, LocalDate startDate, LocalDate endDate, boolean stopped, UUID createdBy,
			Instant createdAt, List<Dose> doses) {

		static Reminder of(MedicineReminder reminder, List<Dose> doses) {
			return new Reminder(reminder.getId(), reminder.getPatientId(), reminder.getMedicine(),
					reminder.getInstructions(), reminder.times(), reminder.getStartDate(), reminder.getEndDate(),
					reminder.isStopped(), reminder.getCreatedBy(), reminder.getCreatedAt(), doses);
		}

		@Override
		public String toString() {
			return "Reminder[" + this.id + "]";
		}

	}

	/** @param takenAt null while not marked as taken */
	public record Dose(Instant dueAt, Instant takenAt) {
	}

	public record Today(ZoneId zone, List<Reminder> reminders) {
	}

}
