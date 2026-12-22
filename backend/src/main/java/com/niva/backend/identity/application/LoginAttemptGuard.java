package com.niva.backend.identity.application;

import com.niva.backend.identity.application.IdentityExceptions.TooManyLoginAttemptsException;
import com.niva.backend.shared.ratelimit.RateLimiter;

import org.springframework.stereotype.Component;

/**
 * Locks out an address or client after too many failed logins, for a fixed time. Every attempt is
 * counted before the password is checked and taken back when the login succeeds, so attempts sent
 * at the same time can't get past the limit. Unknown addresses are locked like known ones. Emails
 * are hashed, so no personal data is written to Redis. If Redis is unavailable, logins keep working.
 */
@Component
class LoginAttemptGuard {

	private final RateLimiter rateLimiter;

	private final IdentityProperties.LoginAttempts limits;

	LoginAttemptGuard(RateLimiter rateLimiter, IdentityProperties properties) {
		this.rateLimiter = rateLimiter;
		this.limits = properties.loginAttempts();
	}

	/** Counts an attempt. Counts as failed until {@link #succeeded} is called. */
	void begin(String normalizedEmail, String clientIp) {
		// In this order: attempts on a locked address must not lock everybody behind a shared client IP.
		if (!this.rateLimiter.tryAcquire(emailKey(normalizedEmail), this.limits.maxPerEmail(), this.limits.window())
				|| !this.rateLimiter.tryAcquire(ipKey(clientIp), this.limits.maxPerIp(), this.limits.window())) {
			throw new TooManyLoginAttemptsException();
		}
	}

	/** The second step belongs to an attempt whose client was already counted. */
	void beginSecondStep(String normalizedEmail) {
		if (!this.rateLimiter.tryAcquire(emailKey(normalizedEmail), this.limits.maxPerEmail(), this.limits.window())) {
			throw new TooManyLoginAttemptsException();
		}
	}

	void succeeded(String normalizedEmail, String clientIp) {
		unlock(normalizedEmail);
		this.rateLimiter.release(ipKey(clientIp));
	}

	void unlock(String normalizedEmail) {
		this.rateLimiter.reset(emailKey(normalizedEmail));
	}

	private static String emailKey(String normalizedEmail) {
		return "login:email:" + RefreshTokenService.hash(normalizedEmail);
	}

	private static String ipKey(String clientIp) {
		return "login:ip:" + clientIp;
	}

}
