package com.niva.backend.doctor.domain;

import java.time.DayOfWeek;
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

/** Weekly recurring working hours, in minutes after midnight in the hospital's time zone. */
@Entity
@Table(name = "doctor_availability_rules")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AvailabilityRule {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "doctor_id", nullable = false, updatable = false)
	private UUID doctorId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "day_of_week", nullable = false, updatable = false, length = 10)
	private DayOfWeek dayOfWeek;

	@Column(name = "start_minute", nullable = false, updatable = false)
	private int startMinute;

	@Column(name = "end_minute", nullable = false, updatable = false)
	private int endMinute;

	public static AvailabilityRule create(UUID doctorId, DayOfWeek dayOfWeek, int startMinute, int endMinute) {
		AvailabilityRule rule = new AvailabilityRule();
		rule.id = UUID.randomUUID();
		rule.doctorId = doctorId;
		rule.dayOfWeek = dayOfWeek;
		rule.startMinute = startMinute;
		rule.endMinute = endMinute;
		return rule;
	}

}
