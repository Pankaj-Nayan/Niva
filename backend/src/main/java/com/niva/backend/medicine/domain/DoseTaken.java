package com.niva.backend.medicine.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

/** A dose the patient marked as taken. */
@Entity
@Table(name = "medicine_doses_taken")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DoseTaken {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "reminder_id", nullable = false, updatable = false)
	private UUID reminderId;

	@Column(name = "due_at", nullable = false, updatable = false)
	private Instant dueAt;

	@Column(name = "taken_at", nullable = false, updatable = false)
	private Instant takenAt;

	public static DoseTaken of(UUID reminderId, Instant dueAt, Instant now) {
		DoseTaken taken = new DoseTaken();
		taken.id = UUID.randomUUID();
		taken.reminderId = reminderId;
		taken.dueAt = dueAt;
		taken.takenAt = now;
		return taken;
	}

}
