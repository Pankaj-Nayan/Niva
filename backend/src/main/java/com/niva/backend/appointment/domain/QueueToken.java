package com.niva.backend.appointment.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "queue_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QueueToken {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "doctor_id", nullable = false, updatable = false)
	private UUID doctorId;

	@Column(name = "appointment_id", nullable = false, updatable = false)
	private UUID appointmentId;

	/** In the hospital's time zone. */
	@Column(name = "queue_day", nullable = false, updatable = false)
	private LocalDate day;

	@Column(nullable = false, updatable = false)
	private int number;

	/** Null while waiting. */
	@Column(name = "called_at")
	private Instant calledAt;

	@Column(name = "called_by")
	private UUID calledBy;

	@Version
	private Long version;

	public static QueueToken of(Appointment appointment, LocalDate day, int number) {
		QueueToken token = new QueueToken();
		token.id = UUID.randomUUID();
		token.doctorId = appointment.getDoctorId();
		token.appointmentId = appointment.getId();
		token.day = day;
		token.number = number;
		return token;
	}

	public void call(UUID userId, Instant now) {
		this.calledAt = now;
		this.calledBy = userId;
	}

	public void waitAgain() {
		this.calledAt = null;
		this.calledBy = null;
	}

}
