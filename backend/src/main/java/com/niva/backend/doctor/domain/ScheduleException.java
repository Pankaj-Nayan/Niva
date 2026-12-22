package com.niva.backend.doctor.domain;

import java.time.Instant;
import java.time.LocalDate;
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

/** A deviation from the weekly rules: the same hours on every date of an inclusive range. */
@Entity
@Table(name = "doctor_schedule_exceptions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScheduleException {

	public static final int MINUTES_PER_DAY = 1440;

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "doctor_id", nullable = false, updatable = false)
	private UUID doctorId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private ExceptionKind kind;

	@Column(name = "start_date", nullable = false, updatable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false, updatable = false)
	private LocalDate endDate;

	@Column(name = "start_minute", nullable = false, updatable = false)
	private int startMinute;

	@Column(name = "end_minute", nullable = false, updatable = false)
	private int endMinute;

	@Column(updatable = false, length = 200)
	private String reason;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public static ScheduleException create(UUID doctorId, ExceptionKind kind, LocalDate startDate, LocalDate endDate,
			int startMinute, int endMinute, String reason, Instant now) {
		ScheduleException exception = new ScheduleException();
		exception.id = UUID.randomUUID();
		exception.doctorId = doctorId;
		exception.kind = kind;
		exception.startDate = startDate;
		exception.endDate = endDate;
		exception.startMinute = startMinute;
		exception.endMinute = endMinute;
		exception.reason = reason;
		exception.createdAt = now;
		return exception;
	}

	public boolean covers(LocalDate date) {
		return !date.isBefore(this.startDate) && !date.isAfter(this.endDate);
	}

	public boolean isAllDay() {
		return this.startMinute == 0 && this.endMinute == MINUTES_PER_DAY;
	}

}
