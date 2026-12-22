package com.niva.backend.identity.application;

import java.time.Duration;
import java.util.Set;

import com.niva.backend.shared.security.Role;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("niva.identity")
public record IdentityProperties(
		@DefaultValue("15m") Duration accessTokenTtl,
		@DefaultValue("14d") Duration refreshTokenTtl,
		@DefaultValue RefreshCookie refreshCookie,
		@DefaultValue LoginAttempts loginAttempts,
		@DefaultValue BootstrapAdmin bootstrapAdmin,
		@DefaultValue Invites invites,
		@DefaultValue PasswordResets passwordResets,
		@DefaultValue Mfa mfa) {

	/**
	 * @param requiredRoles these users can't log in without a second step
	 * @param challengeTtl time to finish the second step
	 * @param maxAttemptsPerDay codes checked per account and day, right ones included. Only somebody who
	 *     knows the password can use them up
	 */
	public record Mfa(
			@DefaultValue({ "HOSPITAL_ADMIN", "PLATFORM_ADMIN" }) Set<Role> requiredRoles,
			@DefaultValue("10m") Duration challengeTtl,
			@DefaultValue("30") int maxAttemptsPerDay) {
	}

	/**
	 * First platform administrator, created at startup if both email and password are set.
	 * Supply them from a secret store via environment variables, never in a committed file.
	 */
	public record BootstrapAdmin(String email, String password,
			@DefaultValue("Platform Administrator") String displayName) {

		@Override
		public String toString() {
			return "BootstrapAdmin[email=" + this.email + ", password=***, displayName=" + this.displayName + "]";
		}

	}

	/**
	 * @param secure set {@code false} only for plain-HTTP local development
	 * @param path the cookie is sent only to the auth endpoints that need it
	 */
	public record RefreshCookie(
			@DefaultValue("niva_refresh") String name,
			@DefaultValue("true") boolean secure,
			@DefaultValue("/api/v1/auth") String path) {
	}

	/**
	 * @param ttl how long an invite can be accepted after it was created or resent
	 * @param maxAcceptAttemptsPerIp accept requests allowed per client IP and window
	 */
	public record Invites(
			@DefaultValue("72h") Duration ttl,
			@DefaultValue("10") int maxAcceptAttemptsPerIp,
			@DefaultValue("15m") Duration acceptWindow) {
	}

	/**
	 * @param ttl how long a link works, counted from the request
	 * @param window period of all three limits. Unknown addresses count like known ones
	 */
	public record PasswordResets(
			@DefaultValue("1h") Duration ttl,
			@DefaultValue("3") int maxRequestsPerEmail,
			@DefaultValue("10") int maxRequestsPerIp,
			@DefaultValue("10") int maxConfirmsPerIp,
			@DefaultValue("1h") Duration window) {
	}

	/** Failed-login throttling window, counted separately per email and per client IP. */
	public record LoginAttempts(
			@DefaultValue("5") int maxPerEmail,
			@DefaultValue("20") int maxPerIp,
			@DefaultValue("15m") Duration window) {
	}

}
