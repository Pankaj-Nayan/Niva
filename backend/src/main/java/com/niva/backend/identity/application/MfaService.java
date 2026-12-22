package com.niva.backend.identity.application;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.niva.backend.identity.application.IdentityExceptions.InvalidMfaCodeException;
import com.niva.backend.identity.application.IdentityExceptions.MfaExpiredException;
import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.crypto.Encryption;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.web.ServiceUnavailableException;
import com.niva.backend.shared.web.TooManyRequestsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The second login step: a code from an authenticator app. Between the steps the client holds a
 * challenge, a random token that is stored hashed in Redis and opens nothing but these endpoints.
 */
@Service
public class MfaService {

	private static final Logger log = LoggerFactory.getLogger(MfaService.class);

	private static final String CHALLENGE = "identity:mfa-challenge:";

	private static final int RECOVERY_CODES = 10;

	private final SecureRandom random = new SecureRandom();

	private final JdbcClient jdbc;

	private final StringRedisTemplate redis;

	private final Encryption encryption;

	private final RateLimiter rateLimiter;

	private final IdentityProperties.Mfa settings;

	private final Clock clock;

	MfaService(JdbcClient jdbc, StringRedisTemplate redis, Encryption encryption, RateLimiter rateLimiter,
			IdentityProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.redis = redis;
		this.encryption = encryption;
		this.rateLimiter = rateLimiter;
		this.settings = properties.mfa();
		this.clock = clock;
	}

	/** What the user still has to do after the right password, if anything. */
	Optional<Step> nextStep(User user) {
		if (isEnabled(user.getId())) {
			return Optional.of(Step.VERIFY);
		}
		return isRequired(user) ? Optional.of(Step.SETUP) : Optional.empty();
	}

	/** Whether the user must set it up before going on, for example because the role now needs it. */
	boolean isSetupMissing(User user) {
		return isRequired(user) && !isEnabled(user.getId());
	}

	Challenge challenge(User user, Step step) {
		byte[] bytes = new byte[32];
		this.random.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		try {
			this.redis.opsForValue().set(key(token), user.getId() + "|" + user.getTokenVersion() + "|" + step,
					this.settings.challengeTtl());
		}
		catch (DataAccessException ex) {
			throw unavailable(ex);
		}
		return new Challenge(step, token, this.settings.challengeTtl());
	}

	/** The account behind a challenge for this step. */
	Pending pending(String token, Step step) {
		String stored;
		try {
			stored = this.redis.opsForValue().get(key(token));
		}
		catch (DataAccessException ex) {
			throw unavailable(ex);
		}
		String[] parts = (stored != null) ? stored.split("\\|") : new String[0];
		if (parts.length != 3 || !parts[2].equals(step.name())) {
			throw new MfaExpiredException();
		}
		return new Pending(UUID.fromString(parts[0]), Integer.parseInt(parts[1]));
	}

	void close(String token) {
		try {
			this.redis.delete(key(token));
		}
		catch (DataAccessException ex) {
			throw unavailable(ex);
		}
	}

	/** Always a new secret: an earlier one may have been seen by somebody who only knew the password. */
	@Transactional
	Setup beginSetup(User user) {
		byte[] bytes = new byte[Totp.SECRET_BYTES];
		this.random.nextBytes(bytes);
		String secret = Totp.base32(bytes);
		this.jdbc.sql("""
				insert into identity_mfa (user_id, secret, created_at, last_used_step) values (uuid_to_bin(:id), :secret, :now, 0)
				on duplicate key update
					secret = if(confirmed_at is null, values(secret), secret), created_at = values(created_at)""")
			.param("id", user.getId().toString())
			.param("secret", this.encryption.encrypt(secret, context(user.getId())))
			.param("now", Timestamp.from(this.clock.instant()))
			.update();
		String account = URLEncoder.encode(user.getEmail(), StandardCharsets.UTF_8);
		return new Setup(secret, "otpauth://totp/Niva:" + account + "?secret=" + secret + "&issuer=Niva");
	}

	/** Turns it on after the first right code. @return the recovery codes, shown only now */
	@Transactional
	List<String> confirmSetup(User user, String code) {
		if (!useCode(user.getId(), code, false)) {
			throw new InvalidMfaCodeException();
		}
		this.jdbc.sql("update identity_mfa set confirmed_at = :now where user_id = uuid_to_bin(:id)")
			.param("now", Timestamp.from(this.clock.instant()))
			.param("id", user.getId().toString())
			.update();
		List<String> codes = new ArrayList<>();
		for (int i = 0; i < RECOVERY_CODES; i++) {
			byte[] bytes = new byte[10];
			this.random.nextBytes(bytes);
			String recoveryCode = Totp.base32(bytes);
			this.jdbc.sql("insert into identity_mfa_recovery_codes (user_id, code_hash) values (uuid_to_bin(?), ?)")
				.params(user.getId().toString(), RefreshTokenService.hash(recoveryCode))
				.update();
			codes.add(recoveryCode.replaceAll("(.{4})(?!$)", "$1-"));
		}
		log.info("MFA set up for user {}", user.getId());
		return codes;
	}

	/**
	 * Checks a code from the app, or a recovery code. A recovery code means that the device is gone, so
	 * it removes the setup and the user starts again with a new device.
	 * @return whether login is complete; otherwise the user must set it up again
	 */
	@Transactional
	boolean verify(User user, String code) {
		if (!this.rateLimiter.tryAcquire("mfa:" + user.getId(), this.settings.maxAttemptsPerDay(), Duration.ofDays(1))) {
			throw new TooManyRequestsException();
		}
		String compact = code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
		if (compact.matches("\\d{6}")) {
			if (useCode(user.getId(), compact, true)) {
				return true;
			}
		}
		else if (this.jdbc
			.sql("delete from identity_mfa_recovery_codes where user_id = uuid_to_bin(?) and code_hash = ?")
			.params(user.getId().toString(), RefreshTokenService.hash(compact))
			.update() == 1) {
			remove(user.getId());
			log.warn("MFA of user {} removed with a recovery code", user.getId());
			return false;
		}
		throw new InvalidMfaCodeException();
	}

	@Transactional
	void remove(UUID userId) {
		this.jdbc.sql("delete from identity_mfa where user_id = uuid_to_bin(?)").param(userId.toString()).update();
	}

	@Transactional(readOnly = true)
	Set<UUID> enabledAmong(UUID hospitalId) {
		return this.jdbc.sql("""
				select bin_to_uuid(m.user_id) from identity_mfa m join identity_users u on u.id = m.user_id
				where u.hospital_id = uuid_to_bin(?) and m.confirmed_at is not null""")
			.param(hospitalId.toString())
			.query(String.class)
			.stream()
			.map(UUID::fromString)
			.collect(Collectors.toSet());
	}

	/** Accepts each code once: the update succeeds only for a later time step than the last one used. */
	private boolean useCode(UUID userId, String code, boolean confirmed) {
		Optional<String> stored = this.jdbc
			.sql("select secret from identity_mfa where user_id = uuid_to_bin(?) and (confirmed_at is not null) = ?")
			.params(userId.toString(), confirmed)
			.query(String.class)
			.optional();
		if (stored.isEmpty()) {
			return false;
		}
		Instant now = this.clock.instant();
		OptionalLong step = Totp
			.matchingStep(Totp.fromBase32(this.encryption.decrypt(stored.get(), context(userId))), code, now);
		return step.isPresent() && this.jdbc
			.sql("update identity_mfa set last_used_step = :step where user_id = uuid_to_bin(:id) and last_used_step < :step")
			.param("step", step.getAsLong())
			.param("id", userId.toString())
			.update() == 1;
	}

	private boolean isEnabled(UUID userId) {
		return this.jdbc
			.sql("select count(*) from identity_mfa where user_id = uuid_to_bin(?) and confirmed_at is not null")
			.param(userId.toString())
			.query(Integer.class)
			.single() > 0;
	}

	private boolean isRequired(User user) {
		return this.settings.requiredRoles().contains(user.getRole());
	}

	private static ServiceUnavailableException unavailable(DataAccessException ex) {
		log.warn("MFA unavailable (Redis error): {}", ex.getClass().getSimpleName());
		return new ServiceUnavailableException("Logging in is not possible right now. Try again.");
	}

	private static String key(String token) {
		return CHALLENGE + RefreshTokenService.hash(token);
	}

	private static String context(UUID userId) {
		return "identity_mfa.secret:" + userId;
	}

	record Pending(UUID userId, int tokenVersion) {
	}

	public enum Step {

		/** Enter a code. */
		VERIFY,

		/** Set up an authenticator app first. */
		SETUP

	}

	public record Challenge(Step step, String token, Duration validFor) {

		@Override
		public String toString() {
			return "Challenge[" + this.step + "]";
		}

	}

	public record Setup(String secret, String uri) {

		@Override
		public String toString() {
			return "Setup[***]";
		}

	}

}
