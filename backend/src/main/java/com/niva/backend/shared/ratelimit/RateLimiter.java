package com.niva.backend.shared.ratelimit;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Fixed-window request counter in Redis, shared by all instances. If Redis is unavailable it
 * fails open and logs a warning, like the login throttle. Keys must not contain personal data.
 */
@Component
public class RateLimiter {

	private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

	private static final String PREFIX = "rate-limit:";

	private final StringRedisTemplate redis;

	RateLimiter(StringRedisTemplate redis) {
		this.redis = redis;
	}

	/** Counts one request and returns whether it is still within the limit. */
	public boolean tryAcquire(String key, int limit, Duration window) {
		try {
			String redisKey = PREFIX + key;
			Long count = this.redis.opsForValue().increment(redisKey);
			if (count != null && count == 1L) {
				this.redis.expire(redisKey, window);
			}
			return count == null || count <= limit;
		}
		catch (DataAccessException ex) {
			log.warn("Rate limiting unavailable (Redis error): {}", ex.getMessage());
			return true;
		}
	}

}
