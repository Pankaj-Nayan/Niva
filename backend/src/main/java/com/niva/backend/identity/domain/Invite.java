package com.niva.backend.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.niva.backend.shared.security.Role;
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

/** A single-use invitation to join one hospital with one role. Stores only the token's hash. */
@Entity
@Table(name = "identity_invites")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Invite {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(nullable = false, updatable = false, length = 320)
	private String email;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private Role role;

	/** Department a doctor will join. */
	@Column(name = "department_id", updatable = false)
	private UUID departmentId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "token_hash", nullable = false, length = 64)
	private String tokenHash;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "accepted_at")
	private Instant acceptedAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "invited_by", nullable = false, updatable = false)
	private UUID invitedBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	/**
	 * @param hospitalId set explicitly because platform admins invite from the unfiltered
	 *     platform scope; in a hospital scope Hibernate rejects any other hospital
	 */
	public static Invite create(UUID hospitalId, String normalizedEmail, Role role, UUID departmentId,
			String tokenHash, UUID invitedBy, Instant now, Duration ttl) {
		if (!role.isTenantScoped()) {
			throw new IllegalArgumentException("Role " + role + " cannot be invited");
		}
		Invite invite = new Invite();
		invite.id = UUID.randomUUID();
		invite.hospitalId = hospitalId;
		invite.email = normalizedEmail;
		invite.role = role;
		invite.departmentId = departmentId;
		invite.tokenHash = tokenHash;
		invite.invitedBy = invitedBy;
		invite.expiresAt = now.plus(ttl);
		invite.createdAt = now;
		invite.updatedAt = now;
		return invite;
	}

	public InviteStatus status(Instant now) {
		if (this.acceptedAt != null) {
			return InviteStatus.ACCEPTED;
		}
		if (this.revokedAt != null) {
			return InviteStatus.REVOKED;
		}
		return now.isBefore(this.expiresAt) ? InviteStatus.PENDING : InviteStatus.EXPIRED;
	}

	/** Neither accepted nor revoked. An expired invite is still open: it can be resent. */
	public boolean isOpen() {
		return this.acceptedAt == null && this.revokedAt == null;
	}

	public void replaceToken(String tokenHash) {
		this.tokenHash = tokenHash;
	}

	public void extend(Instant now, Duration ttl) {
		this.expiresAt = now.plus(ttl);
	}

	public void accept(Instant now) {
		this.acceptedAt = now;
	}

	public void revoke(Instant now) {
		this.revokedAt = now;
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
