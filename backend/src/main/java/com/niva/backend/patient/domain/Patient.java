package com.niva.backend.patient.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.niva.backend.patient.Relationship;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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

	/** E.164, unique within the hospital. Null for a family member reached through {@link #guardian}, and once anonymized. */
	@PersonalData
	@Column(length = 16)
	private String phone;

	@PersonalData
	@Convert(converter = EncryptedColumns.Email.class)
	@Column(length = 2000)
	private String email;

	@PersonalData
	@Convert(converter = EncryptedColumns.DateOfBirth.class)
	@Column(name = "date_of_birth", length = 100)
	private LocalDate dateOfBirth;

	@PersonalData
	@Convert(converter = EncryptedColumns.GenderText.class)
	@Column(length = 100)
	private Gender gender;

	/** Administrative notes such as "needs wheelchair access". Not a medical record. */
	@PersonalData
	@Convert(converter = EncryptedColumns.Notes.class)
	@Column(length = 3000)
	private String notes;

	/** Of messages. Null: the hospital's language. */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20)
	private Language language;

	/** Whose phone number reaches this patient. Has no guardian itself. */
	@ManyToOne(fetch = FetchType.EAGER)
	@JoinColumn(name = "guardian_id")
	private Patient guardian;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20)
	private Relationship relationship;

	/** When the holder of the number agreed that this patient is reached through it. */
	@Column(name = "family_consent_at")
	private Instant familyConsentAt;

	/** Staff who recorded the consent; null: the caller themselves, after verifying the number. */
	@Column(name = "family_consent_by")
	private UUID familyConsentBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "anonymized_at")
	private Instant anonymizedAt;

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
		if (normalizedPhone != null) { // a family member who gets a number of their own leaves the family
			this.guardian = null;
			this.relationship = null;
			this.familyConsentAt = null;
			this.familyConsentBy = null;
		}
		else if (this.guardian == null) {
			throw new IllegalArgumentException("A patient needs a phone number or a family member's");
		}
		this.phone = normalizedPhone;
		this.email = email;
		this.dateOfBirth = dateOfBirth;
		this.gender = gender;
		this.notes = notes;
		this.language = language;
	}

	/**
	 * Reaches this patient through the number of {@code guardian}, who agreed to it.
	 * @param consentBy staff who recorded the consent; null if the caller gave it after verifying the number
	 */
	public void joinFamily(Patient guardian, Relationship relationship, UUID consentBy, Instant now) {
		if (guardian.guardian != null || guardian.isAnonymized() || guardian.phone == null || guardian.id.equals(this.id)) {
			throw new IllegalArgumentException("Not a holder of a phone number");
		}
		this.guardian = guardian;
		this.phone = null;
		this.relationship = relationship;
		this.familyConsentBy = consentBy;
		this.familyConsentAt = now;
	}

	/** The patient's own number, or the guardian's. Null if neither can be reached. */
	public String contactPhone() {
		if (this.phone != null || this.guardian == null || this.guardian.isAnonymized()) {
			return this.phone;
		}
		return this.guardian.phone;
	}

	public boolean isFamilyMember() {
		return this.guardian != null;
	}

	public boolean isAnonymized() {
		return this.anonymizedAt != null;
	}

	public void anonymize(Instant now) {
		this.fullName = "Deleted patient";
		this.phone = null;
		this.email = null;
		this.dateOfBirth = null;
		this.gender = null;
		this.notes = null;
		this.language = null;
		this.guardian = null;
		this.relationship = null;
		this.familyConsentAt = null;
		this.familyConsentBy = null;
		this.anonymizedAt = now;
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
