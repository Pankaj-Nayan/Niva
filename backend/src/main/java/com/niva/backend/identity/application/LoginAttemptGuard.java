package com.niva.backend.identity.application;

import com.niva.backend.identity.application.IdentityExceptions.TooManyLoginAttemptsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Throttles failed logins using Redis counters with a fixed window. Emails are hashed so no
 * PII is written to Redis. If Redis is unavailable the guard fails open (logins keep working)
 * and logs a warning.
 */
@Component
class LoginAttemptGuard {

	private static final Logger log = LoggerFactory.getLogger(LoginAttemptGuard.class);

	private static final String PREFIX = "identity:login-failures:";

	private final StringRedisTemplate redis;

	private final IdentityProperties.LoginAttempts limits;

	LoginAttemptGuard(StringRedisTemplate redis, IdentityProperties properties) {
		this.redis = redis;
		this.limits = properties.loginAttempts();
	}

	void checkAllowed(String normalizedEmail, String clientIp) {
		if (count(emailKey(normalizedEmail)) >= this.limits.maxPerEmail()
				|| count(ipKey(clientIp)) >= this.limits.maxPerIp()) {
			throw new TooManyLoginAttemptsException();
		}
	}

	void recordFailure(String normalizedEmail, String clientIp) {
		increment(emailKey(normalizedEmail));
		increment(ipKey(clientIp));
	}

	void recordSuccess(String normalizedEmail) {
		try {
			this.redis.delete(emailKey(normalizedEmail));
		}
		catch (DataAccessException ex) {
			log.warn("Could not reset login failure counter: {}", ex.getMessage());
		}
	}

	private long count(String key) {
		try {
			String value = this.redis.opsForValue().get(key);
			return (value != null) ? Long.parseLong(value) : 0;
		}
		catch (DataAccessException ex) {
			log.warn("Login throttling unavailable (Redis error): {}", ex.getMessage());
			return 0;
		}
	}

	private void increment(String key) {
		try {
			Long value = this.redis.opsForValue().increment(key);
			if (value != null && value == 1L) {
				this.redis.expire(key, this.limits.window());
			}
		}
		catch (DataAccessException ex) {
			log.warn("Could not record login failure (Redis error): {}", ex.getMessage());
		}
	}

	private static String emailKey(String normalizedEmail) {
		return PREFIX + "email:" + RefreshTokenService.hash(normalizedEmail);
	}

	private static String ipKey(String clientIp) {
		return PREFIX + "ip:" + clientIp;
	}

}
