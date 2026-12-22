package com.niva.backend.appointment.domain;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentSource;
import com.niva.backend.appointment.AppointmentStatus;
import com.niva.backend.appointment.BookingCommand;
import com.niva.backend.shared.privacy.PersonalData;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "appointments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Appointment {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "patient_id", nullable = false, updatable = false)
	private UUID patientId;

	@Column(name = "doctor_id", nullable = false, updatable = false)
	private UUID doctorId;

	/** The doctor's department at booking time. */
	@Column(name = "department_id", nullable = false, updatable = false)
	private UUID departmentId;

	@Column(name = "start_at", nullable = false)
	private Instant startAt;

	@Column(name = "end_at", nullable = false)
	private Instant endAt;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private AppointmentStatus status;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private AppointmentSource source;

	@PersonalData
	@Convert(converter = EncryptedColumns.Reason.class)
	@Column(updatable = false, length = 1200)
	private String reason;

	@Setter
	@PersonalData
	@Convert(converter = EncryptedColumns.CancelReason.class)
	@Column(name = "cancel_reason", length = 1200)
	private String cancelReason;

	@Column(name = "idempotency_key", updatable = false, length = 100)
	private String idempotencyKey;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "request_hash", updatable = false, length = 64)
	private String requestHash;

	@Column(name = "created_by", updatable = false)
	private UUID createdBy;

	/** When to send the reminder. Null once sent, or if none is needed. */
	@Column(name = "reminder_due_at")
	private Instant reminderDueAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static Appointment book(BookingCommand command, UUID departmentId, Instant endAt, String requestHash,
			Instant reminderDueAt, Instant now) {
		Appointment appointment = new Appointment();
		appointment.id = UUID.randomUUID();
		appointment.patientId = command.patientId();
		appointment.doctorId = command.doctorId();
		appointment.departmentId = departmentId;
		appointment.startAt = command.startAt();
		appointment.endAt = endAt;
		appointment.status = AppointmentStatus.BOOKED;
		appointment.source = command.source();
		appointment.reason = command.reason();
		appointment.idempotencyKey = command.idempotencyKey();
		appointment.requestHash = requestHash;
		appointment.createdBy = command.bookedBy();
		appointment.reminderDueAt = reminderDueAt;
		appointment.createdAt = now;
		appointment.updatedAt = now;
		return appointment;
	}

	public void reschedule(Instant startAt, Instant endAt, Instant reminderDueAt) {
		this.startAt = startAt;
		this.endAt = endAt;
		this.reminderDueAt = reminderDueAt;
	}

	public void changeStatus(AppointmentStatus status) {
		this.status = status;
		this.reminderDueAt = null;
	}

	public void reminderSent() {
		this.reminderDueAt = null;
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
