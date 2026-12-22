package com.niva.backend.receptionist.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.niva.backend.shared.privacy.PersonalData;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** A phone or computer on which a patient stays signed in at one hospital. */
@Entity
@Table(name = "patient_devices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PatientDevice {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@PersonalData
	@Column(nullable = false, updatable = false, length = 16)
	private String phone;

	@Column(nullable = false, updatable = false, length = 60)
	private String name;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "token_hash", nullable = false, length = 64)
	private String tokenHash;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "previous_token_hash", length = 64)
	private String previousTokenHash;

	@Column(name = "session_id")
	private UUID sessionId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "last_used_at", nullable = false)
	private Instant lastUsedAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Version
	private Long version;

	public static PatientDevice remember(String phone, String name, String tokenHash, Instant now, Duration validFor) {
		PatientDevice device = new PatientDevice();
		device.id = UUID.randomUUID();
		device.phone = phone;
		device.name = name;
		device.tokenHash = tokenHash;
		device.createdAt = now;
		device.lastUsedAt = now;
		device.expiresAt = now.plus(validFor);
		return device;
	}

	public boolean isExpired(Instant now) {
		return !now.isBefore(this.expiresAt);
	}

	/**
	 * Whether this is the latest token, or the one before. That one works until its successor is used:
	 * on a bad connection the answer with the successor may never have arrived.
	 */
	public boolean accepts(String hash) {
		return hash.equals(this.tokenHash) || hash.equals(this.previousTokenHash);
	}

	/** @param presentedHash the accepted token that is replaced */
	public void rotate(String presentedHash, String nextHash, Instant now, Duration validFor) {
		if (presentedHash.equals(this.tokenHash)) {
			this.previousTokenHash = presentedHash;
		}
		this.tokenHash = nextHash;
		this.lastUsedAt = now;
		this.expiresAt = now.plus(validFor);
	}

	public void continueWith(UUID conversation) {
		this.sessionId = conversation;
	}

}
