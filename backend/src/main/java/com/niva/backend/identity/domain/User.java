package com.niva.backend.identity.domain;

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
import org.hibernate.type.SqlTypes;

/**
 * A login account. Deliberately not tenant-filtered ({@code @TenantId}): login resolves accounts
 * by email before any tenant is known. {@code hospitalId} is enforced here instead: required for
 * tenant roles, and forbidden for platform admins.
 */
@Entity
@Table(name = "identity_users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

	@Id
	private UUID id;

	@Column(name = "hospital_id", updatable = false)
	private UUID hospitalId;

	@Column(nullable = false, length = 320)
	private String email;

	@Column(name = "password_hash", nullable = false, length = 100)
	private String passwordHash;

	@Column(name = "display_name", nullable = false, length = 100)
	private String displayName;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Role role;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private UserStatus status;

	/** Access tokens carry this value and stop working as soon as it changes. */
	@Column(name = "token_version", nullable = false)
	private int tokenVersion;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static User create(String normalizedEmail, String passwordHash, String displayName, Role role,
			UUID hospitalId, Instant now) {
		if (role.isTenantScoped() && hospitalId == null) {
			throw new IllegalArgumentException("Role " + role + " requires a hospital");
		}
		if (!role.isTenantScoped() && hospitalId != null) {
			throw new IllegalArgumentException("Role " + role + " must not belong to a hospital");
		}
		User user = new User();
		user.id = UUID.randomUUID();
		user.hospitalId = hospitalId;
		user.email = normalizedEmail;
		user.passwordHash = passwordHash;
		user.displayName = displayName;
		user.role = role;
		user.status = UserStatus.ACTIVE;
		user.createdAt = now;
		user.updatedAt = now;
		return user;
	}

	public boolean isActive() {
		return this.status == UserStatus.ACTIVE;
	}

	public void changePassword(String passwordHash) {
		this.passwordHash = passwordHash;
		this.tokenVersion++;
	}

	/** Every access token issued so far stops working. */
	public void invalidateTokens() {
		this.tokenVersion++;
	}

	public void disable() {
		this.tokenVersion++;
		this.status = UserStatus.DISABLED;
	}

	public void enable() {
		this.status = UserStatus.ACTIVE;
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
