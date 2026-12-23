package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** One step in the history of a case. Never changed. */
@Entity
@Table(name = "care_case_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CareCaseEvent {

	public enum Type {

		OPENED, RAISED, ESCALATED, TAKEN, HANDED_OVER, RESOLVED

	}

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "case_id", nullable = false, updatable = false)
	private UUID caseId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private Type type;

	/** Null: the system did it. */
	@Column(name = "actor_id", updatable = false)
	private UUID actorId;

	@Column(name = "to_user", updatable = false)
	private UUID toUser;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(updatable = false, length = 20)
	private Urgency urgency;

	@Column(nullable = false, updatable = false)
	private Instant at;

	static CareCaseEvent of(CareCase careCase, Type type, UUID actorId, UUID toUser, Instant at) {
		CareCaseEvent event = new CareCaseEvent();
		event.id = UUID.randomUUID();
		event.caseId = careCase.getId();
		event.type = type;
		event.actorId = actorId;
		event.toUser = toUser;
		event.urgency = careCase.getUrgency();
		event.at = at;
		return event;
	}

}
