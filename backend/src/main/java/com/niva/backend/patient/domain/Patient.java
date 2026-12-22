package com.niva.backend.patient.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import jakarta.persistence.Column;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** A patient known to one hospital. A record, not a login account. */
@Entity
@Table(name = "patients")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Patient {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@PersonalData
	@Column(name = "full_name", nullable = false, length = 100)
	private String fullName;

	/** E.164, unique within the hospital. */
	@PersonalData
	@Column(nullable = false, length = 16)
	private String phone;

	@PersonalData
	@Column(length = 320)
	private String email;

	@PersonalData
	@Column(name = "date_of_birth")
	private LocalDate dateOfBirth;

	@PersonalData
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20)
	private Gender gender;

	/** Administrative notes such as "needs wheelchair access". Not a medical record. */
	@PersonalData
	@Column(length = 500)
	private String notes;

	/** Of messages. Null: the hospital's language. */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20)
	private Language language;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static Patient create(Instant now) {
		Patient patient = new Patient();
		patient.id = UUID.randomUUID();
		patient.createdAt = now;
		patient.updatedAt = now;
		return patient;
	}

	public void update(String fullName, String normalizedPhone, String email, LocalDate dateOfBirth, Gender gender,
			String notes, Language language) {
		this.fullName = fullName.strip();
		this.phone = normalizedPhone;
		this.email = email;
		this.dateOfBirth = dateOfBirth;
		this.gender = gender;
		this.notes = notes;
		this.language = language;
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
