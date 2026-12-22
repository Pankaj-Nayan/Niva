package com.niva.backend.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A request to choose a new password. Only the SHA-256 hash of the e-mailed token is stored. */
@Entity
@Table(name = "identity_password_resets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PasswordReset {

	@Id
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	/** Null until the message is delivered. */
	@Column(name = "token_hash", length = 64, columnDefinition = "char(64)")
	private String tokenHash;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(name = "used_at")
	private Instant usedAt;

	@Version
	private Long version;

	public static PasswordReset create(UUID userId, Instant now, Duration ttl) {
		PasswordReset reset = new PasswordReset();
		reset.id = UUID.randomUUID();
		reset.userId = userId;
		reset.createdAt = now;
		reset.expiresAt = now.plus(ttl);
		return reset;
	}

	public boolean isUsable(Instant now) {
		return this.usedAt == null && now.isBefore(this.expiresAt);
	}

	public void replaceToken(String tokenHash) {
		this.tokenHash = tokenHash;
	}

}
