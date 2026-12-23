package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import com.niva.backend.shared.privacy.PersonalData;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/**
 * An urgent conversation as a task for the staff. The assistant and the caller can open a case and raise its
 * urgency; every other change is made by a member of staff, except escalation when nobody took it in time.
 * Each change is kept as a {@link CareCaseEvent}.
 */
@Entity
@Table(name = "care_cases")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CareCase {

	private static final int MAX_NOTE_LENGTH = 500;

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "session_id", nullable = false, updatable = false)
	private UUID sessionId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Urgency urgency;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private CareCaseState state;

	@Column(name = "opened_at", nullable = false, updatable = false)
	private Instant openedAt;

	@Column(name = "due_at", nullable = false)
	private Instant dueAt;

	@Column(name = "assigned_to")
	private UUID assignedTo;

	@Column(name = "assigned_at")
	private Instant assignedAt;

	@Column(name = "resolved_by")
	private UUID resolvedBy;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 30)
	private CareOutcome outcome;

	@PersonalData
	@Convert(converter = EncryptedColumns.OutcomeNote.class)
	@Column(name = "outcome_note", length = 3000)
	private String outcomeNote;

	@Version
	private Long version;

	/** Made by the last change, for the caller to save. */
	@Transient
	private final List<CareCaseEvent> newEvents = new ArrayList<>();

	public static CareCase open(UUID sessionId, Urgency urgency, Instant now, Instant dueAt) {
		if (urgency == Urgency.NONE) {
			throw new IllegalArgumentException("not urgent");
		}
		CareCase careCase = new CareCase();
		careCase.id = UUID.randomUUID();
		careCase.sessionId = sessionId;
		careCase.urgency = urgency;
		careCase.state = CareCaseState.OPEN;
		careCase.openedAt = now;
		careCase.dueAt = dueAt;
		careCase.record(CareCaseEvent.Type.OPENED, null, null, now);
		return careCase;
	}

	/** By the assistant. Never lowers it; a waiting case becomes due sooner. */
	public boolean raise(Urgency raised, Instant now, Instant dueAt) {
		if (!raised.isAbove(this.urgency) || !this.state.isOpen()) {
			return false;
		}
		this.urgency = raised;
		if (this.state == CareCaseState.OPEN && dueAt.isBefore(this.dueAt)) {
			this.dueAt = dueAt;
		}
		record(CareCaseEvent.Type.RAISED, null, null, now);
		return true;
	}

	/** By the system, when nobody took it in time. */
	public boolean escalateIfOverdue(Instant now) {
		if (this.state != CareCaseState.OPEN || this.dueAt.isAfter(now)) {
			return false;
		}
		this.state = CareCaseState.ESCALATED;
		record(CareCaseEvent.Type.ESCALATED, null, null, now);
		return true;
	}

	/** @return false if this member of staff has it already */
	public boolean take(UUID userId, Instant now) {
		requireOpen();
		if (userId.equals(this.assignedTo)) {
			return false;
		}
		if (this.assignedTo != null) {
			throw new CareCaseConflict("Somebody else has already taken this case");
		}
		assign(userId, now);
		record(CareCaseEvent.Type.TAKEN, userId, null, now);
		return true;
	}

	/** Only the one who has it, or a hospital admin, passes it on. */
	public void handOver(UUID actorId, boolean admin, UUID toUser, Instant now) {
		requireOpen();
		if (this.state != CareCaseState.TAKEN) {
			throw new CareCaseConflict("Take the case before handing it over");
		}
		if (!actorId.equals(this.assignedTo) && !admin) {
			throw new CareCaseConflict("Only the member of staff who has the case can hand it over");
		}
		if (toUser.equals(this.assignedTo)) {
			throw new CareCaseConflict("They already have this case");
		}
		assign(toUser, now);
		record(CareCaseEvent.Type.HANDED_OVER, actorId, toUser, now);
	}

	public void resolve(UUID actorId, CareOutcome outcome, String note, Instant now) {
		requireOpen();
		this.state = CareCaseState.RESOLVED;
		this.resolvedBy = actorId;
		this.resolvedAt = now;
		this.outcome = outcome;
		this.outcomeNote = (note == null || note.isBlank()) ? null
				: note.strip().substring(0, Math.min(note.strip().length(), MAX_NOTE_LENGTH));
		record(CareCaseEvent.Type.RESOLVED, actorId, null, now);
	}

	public void forgetNote() {
		this.outcomeNote = null;
	}

	public List<CareCaseEvent> takeNewEvents() {
		List<CareCaseEvent> events = List.copyOf(this.newEvents);
		this.newEvents.clear();
		return events;
	}

	private void assign(UUID userId, Instant now) {
		this.state = CareCaseState.TAKEN;
		this.assignedTo = userId;
		this.assignedAt = now;
	}

	private void requireOpen() {
		if (!this.state.isOpen()) {
			throw new CareCaseConflict("This case is closed");
		}
	}

	private void record(CareCaseEvent.Type type, UUID actorId, UUID toUser, Instant now) {
		this.newEvents.add(CareCaseEvent.of(this, type, actorId, toUser, now));
	}

	/** A change that doesn't fit the case's state. */
	public static class CareCaseConflict extends RuntimeException {

		CareCaseConflict(String message) {
			super(message);
		}

	}

}
