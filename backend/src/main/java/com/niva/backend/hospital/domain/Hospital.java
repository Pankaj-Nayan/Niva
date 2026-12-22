package com.niva.backend.hospital.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import com.niva.backend.shared.i18n.Language;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A tenant. Not tenant-filtered itself: the hospital's own {@code id} is the tenant identifier
 * that every tenant-owned table references through {@code hospital_id}.
 */
@Entity
@Table(name = "hospitals")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Hospital {

	@Id
	private UUID id;

	/** Short, unique, URL-safe identifier (for example {@code city-general}). */
	@Column(nullable = false, length = 50)
	private String code;

	@Column(nullable = false, length = 200)
	private String name;

	/** Administrative contact of the hospital. Null only for hospitals created before V3. */
	@Column(name = "contact_email", length = 320)
	private String contactEmail;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private HospitalStatus status;

	/** IANA zone used to interpret appointment times and opening hours, e.g. {@code Asia/Kolkata}. */
	@Column(name = "time_zone", nullable = false, length = 64)
	private String timeZone;

	/** Of messages to staff, and to patients without a choice of their own. */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Language language;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static Hospital create(String code, String name, ZoneId timeZone, Instant now) {
		Hospital hospital = new Hospital();
		hospital.id = UUID.randomUUID();
		hospital.code = code.strip().toLowerCase(Locale.ROOT);
		hospital.name = name.strip();
		hospital.status = HospitalStatus.ACTIVE;
		hospital.timeZone = timeZone.getId();
		hospital.language = Language.ENGLISH;
		hospital.createdAt = now;
		hospital.updatedAt = now;
		return hospital;
	}

	public static Hospital create(String code, String name, String contactEmail, ZoneId timeZone, Instant now) {
		Hospital hospital = create(code, name, timeZone, now);
		hospital.contactEmail = contactEmail.strip().toLowerCase(Locale.ROOT);
		return hospital;
	}

	public void changeStatus(HospitalStatus status) {
		this.status = status;
	}

	public void changeLanguage(Language language) {
		this.language = language;
	}

	public boolean isActive() {
		return this.status == HospitalStatus.ACTIVE;
	}

	public ZoneId zoneId() {
		return ZoneId.of(this.timeZone);
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
