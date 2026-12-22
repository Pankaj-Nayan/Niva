package com.niva.backend.shared.ratelimit;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Fixed-window request counter in Redis, shared by all instances. If Redis is unavailable it
 * fails open and logs a warning, like the login throttle. Keys must not contain personal data.
 */
@Component
public class RateLimiter {

	private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

	private static final String PREFIX = "rate-limit:";

	/** In one step, so that a crash in between can't leave a counter that never expires. */
	private static final RedisScript<Long> COUNT = RedisScript.of("""
			local count = redis.call('INCR', KEYS[1])
			if redis.call('PTTL', KEYS[1]) < 0 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
			return count""", Long.class);

	private static final RedisScript<Long> RELEASE = RedisScript.of("""
			if tonumber(redis.call('GET', KEYS[1]) or '0') > 0 then return redis.call('DECR', KEYS[1]) end
			return 0""", Long.class);

	private final StringRedisTemplate redis;

	RateLimiter(StringRedisTemplate redis) {
		this.redis = redis;
	}

	/** Counts one request and returns whether it is still within the limit. */
	public boolean tryAcquire(String key, int limit, Duration window) {
		try {
			Long count = this.redis.execute(COUNT, List.of(PREFIX + key), String.valueOf(window.toMillis()));
			return count == null || count <= limit;
		}
		catch (DataAccessException ex) {
			log.warn("Rate limiting unavailable (Redis error): {}", ex.getMessage());
			return true;
		}
	}

	/** Takes back one counted request, for limits that only failures should use up. */
	public void release(String key) {
		change(() -> this.redis.execute(RELEASE, List.of(PREFIX + key)));
	}

	public void reset(String key) {
		change(() -> this.redis.delete(PREFIX + key));
	}

	private static void change(Runnable action) {
		try {
			action.run();
		}
		catch (DataAccessException ex) {
			log.warn("Could not update a rate limit (Redis error): {}", ex.getMessage());
		}
	}

}
