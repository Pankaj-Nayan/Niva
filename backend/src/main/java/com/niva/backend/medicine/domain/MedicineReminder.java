package com.niva.backend.medicine.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.niva.backend.shared.privacy.PersonalData;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

/** A medicine a member of staff told a patient to take at times of the day, from one day to another. */
@Entity
@Table(name = "medicine_reminders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MedicineReminder {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "patient_id", nullable = false, updatable = false)
	private UUID patientId;

	@PersonalData
	@Convert(converter = EncryptedColumns.Medicine.class)
	@Column(nullable = false, updatable = false, length = 1000)
	private String medicine;

	/** As written by staff, such as "after breakfast". */
	@PersonalData
	@Convert(converter = EncryptedColumns.Instructions.class)
	@Column(updatable = false, length = 2000)
	private String instructions;

	/** In the hospital's time zone, ascending. */
	@Column(name = "times_of_day", nullable = false, updatable = false, length = 100)
	private String timesOfDay;

	@Column(name = "start_date", nullable = false, updatable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "stopped_by")
	private UUID stoppedBy;

	@Column(name = "stopped_at")
	private Instant stoppedAt;

	@Version
	private Long version;

	public static MedicineReminder create(UUID patientId, String medicine, String instructions, List<LocalTime> times,
			LocalDate startDate, LocalDate endDate, UUID createdBy, Instant now) {
		MedicineReminder reminder = new MedicineReminder();
		reminder.id = UUID.randomUUID();
		reminder.patientId = patientId;
		reminder.medicine = medicine.strip();
		reminder.instructions = (instructions == null || instructions.isBlank()) ? null : instructions.strip();
		reminder.timesOfDay = times.stream().sorted().distinct().map(LocalTime::toString).collect(Collectors.joining(","));
		reminder.startDate = startDate;
		reminder.endDate = endDate;
		reminder.createdBy = createdBy;
		reminder.createdAt = now;
		return reminder;
	}

	public List<LocalTime> times() {
		return Arrays.stream(this.timesOfDay.split(",")).map(LocalTime::parse).toList();
	}

	public boolean isStopped() {
		return this.stoppedAt != null;
	}

	/** Whether doses are due on this day. */
	public boolean isActiveOn(LocalDate day) {
		return !isStopped() && !day.isBefore(this.startDate) && !day.isAfter(this.endDate);
	}

	/** The doses of one day, as instants. */
	public List<Instant> dosesOn(LocalDate day, ZoneId zone) {
		if (!isActiveOn(day)) {
			return List.of();
		}
		return times().stream().map(time -> day.atTime(time).atZone(zone).toInstant()).toList();
	}

	/** No doses from now on. Kept, so that the patient's history stays complete. */
	public void stop(UUID userId, Instant now) {
		if (!isStopped()) {
			this.stoppedBy = userId;
			this.stoppedAt = now;
		}
	}

}
