package com.niva.backend.doctor.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "doctors")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Doctor {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "department_id", nullable = false)
	private UUID departmentId;

	/** Login account of the doctor. Null for doctors who don't use Niva themselves. */
	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "full_name", nullable = false, length = 100)
	private String fullName;

	@Column(nullable = false, length = 100)
	private String specialization;

	/** Length of one appointment slot. */
	@Column(name = "consultation_minutes", nullable = false)
	private int consultationMinutes;

	/** Inactive doctors can't be booked. */
	@Column(nullable = false)
	private boolean active;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static Doctor create(UUID departmentId, UUID userId, String fullName, String specialization,
			int consultationMinutes, Instant now) {
		Doctor doctor = new Doctor();
		doctor.id = UUID.randomUUID();
		doctor.update(departmentId, userId, fullName, specialization, consultationMinutes, true);
		doctor.createdAt = now;
		doctor.updatedAt = now;
		return doctor;
	}

	public void update(UUID departmentId, UUID userId, String fullName, String specialization,
			int consultationMinutes, boolean active) {
		this.departmentId = departmentId;
		this.userId = userId;
		this.fullName = fullName.strip();
		this.specialization = specialization.strip();
		this.consultationMinutes = consultationMinutes;
		this.active = active;
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
