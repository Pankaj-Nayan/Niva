package com.niva.backend.department.domain;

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
@Table(name = "departments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Department {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(length = 500)
	private String description;

	/** Inactive departments keep their history but can't be used for new doctors. */
	@Column(nullable = false)
	private boolean active;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static Department create(String name, String description, Instant now) {
		Department department = new Department();
		department.id = UUID.randomUUID();
		department.update(name, description, true);
		department.createdAt = now;
		department.updatedAt = now;
		return department;
	}

	public void update(String name, String description, boolean active) {
		this.name = name.strip();
		this.description = description;
		this.active = active;
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
