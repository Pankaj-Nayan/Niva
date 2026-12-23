package com.niva.backend.receptionist.domain;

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

/** A member of staff on duty for urgent cases. */
@Entity
@Table(name = "care_duty")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CareDuty {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(nullable = false, updatable = false)
	private Instant since;

	public static CareDuty start(UUID userId, Instant now) {
		CareDuty duty = new CareDuty();
		duty.id = UUID.randomUUID();
		duty.userId = userId;
		duty.since = now;
		return duty;
	}

}
