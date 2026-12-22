package com.niva.backend.receptionist.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.notification.SmsSender;
import com.niva.backend.notification.SmsSender.NumberRefusedException;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.receptionist.application.PatientDevices.SignedIn;
import com.niva.backend.receptionist.application.ReceptionistProperties.PatientChat;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;
import com.niva.backend.shared.web.ServiceUnavailableException;
import com.niva.backend.shared.web.TooManyRequestsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Proves with a one-time code that a visitor of a hospital's website has the phone number they give.
 * <p>
 * Codes live only in Redis, hashed, for a few minutes. The answers never tell whether a number
 * belongs to a patient: nothing here looks that up. The hospital comes from the public address of the
 * page. That is safe because it selects no data: the token issued at the end binds the caller to
 * that hospital and number.
 */
@Service
public class PatientVerification {

	private static final Logger log = LoggerFactory.getLogger(PatientVerification.class);

	private static final String PREFIX = "receptionist:verification:";

	private final SecureRandom random = new SecureRandom();

	private final StringRedisTemplate redis;

	private final HospitalDirectory hospitals;

	private final PatientDirectory patients;

	private final ReceptionistChat chat;

	private final ServiceTokenIssuer tokens;

	private final Optional<SmsSender> smsSender;

	private final RateLimiter rateLimiter;

	private final PatientDevices devices;

	private final PatientChat settings;

	PatientVerification(StringRedisTemplate redis, HospitalDirectory hospitals, PatientDirectory patients,
			ReceptionistChat chat, ServiceTokenIssuer tokens, Optional<SmsSender> smsSender, RateLimiter rateLimiter,
			PatientDevices devices, ReceptionistProperties properties) {
		this.redis = redis;
		this.hospitals = hospitals;
		this.patients = patients;
		this.chat = chat;
		this.tokens = tokens;
		this.smsSender = smsSender;
		this.rateLimiter = rateLimiter;
		this.devices = devices;
		this.settings = properties.patientChat();
	}

	/** The hospital, if it exists and offers the chat. */
	public HospitalInfo hospital(String slug, String clientIp) {
		requireFewRequests(clientIp);
		return hospital(slug);
	}

	private HospitalInfo hospital(String slug) {
		HospitalInfo hospital = this.hospitals.findActiveBySlug(slug).orElseThrow(PatientVerification::unavailable);
		if (this.smsSender.isEmpty()
				|| !TenantContext.callAs(TenantScope.hospital(hospital.id()), this.chat::isOpenToPatients)) {
			throw unavailable();
		}
		return hospital;
	}

	/** Where codes can be sent, such as +91. */
	public List<String> countryCodes() {
		return this.settings.smsPrefixes();
	}

	/** How long to wait before the next code. */
	public Duration codeCooldown() {
		return this.settings.codeCooldown();
	}

	/** Sends a code. @return the id needed to confirm it */
	public UUID start(String slug, String phone, Language language, String clientIp) {
		HospitalInfo hospital = hospital(slug);
		String number = this.patients.normalizePhone(phone);
		if (this.settings.smsPrefixes().stream().noneMatch(number::startsWith)) {
			throw new InvalidRequestException("Codes can't be sent to this country");
		}
		requireWithinLimits(hospital.id(), number, clientIp);
		UUID id = UUID.randomUUID();
		String code = "%06d".formatted(this.random.nextInt(1_000_000));
		String key = key(hospital.id(), id);
		try {
			this.redis.opsForValue().set(key, String.join("|", Sha256.hex(id + code), language.name(), number),
					this.settings.codeTtl());
			this.smsSender.orElseThrow()
				.send(number, text(language, hospital.name(), code, this.settings.appUrl().getHost()),
						this.settings.codeTtl());
		}
		catch (NumberRefusedException ex) {
			this.redis.delete(key);
			throw new InvalidRequestException("This number can't receive text messages");
		}
		catch (RuntimeException ex) {
			this.rateLimiter.release(cooldownKey(number)); // so that they can try again right away
			// Without the message: a provider might quote the number.
			log.warn("Verification code could not be sent: {}", ex.getClass().getSimpleName());
			throw new ServiceUnavailableException("The code could not be sent. Try again.");
		}
		return id;
	}

	/**
	 * Exchanges the right code, once, for a conversation.
	 * @param deviceName to stay signed in on this device, or null
	 */
	public SignedIn confirm(String slug, UUID id, String code, String deviceName, String clientIp) {
		requireFewRequests(clientIp);
		HospitalInfo hospital = hospital(slug);
		String key = key(hospital.id(), id);
		String[] pending = take(key, Sha256.hex(id + code));
		return TenantContext.callAs(TenantScope.hospital(hospital.id()), () -> {
			Language language = Language.valueOf(pending[1]);
			if (deviceName != null) {
				return this.devices.remember(pending[2], deviceName, language);
			}
			ReceptionistSession session = this.chat.startForPatient(pending[2], language);
			log.info("Patient conversation {} started", session.getId());
			return new SignedIn(new PatientAccess(this.tokens.patientToken(hospital.id(), session.getId()),
					this.settings.tokenTtl(), session.getId()), null, null);
		});
	}

	private String[] take(String key, String codeHash) {
		try {
			String stored = this.redis.opsForValue().get(key);
			if (stored == null) {
				throw new WrongCodeException();
			}
			Long attempts = this.redis.opsForValue().increment(key + ":attempts");
			this.redis.expire(key + ":attempts", this.settings.codeTtl());
			String[] pending = stored.split("\\|", 3);
			if (attempts == null || attempts > this.settings.maxAttempts()) {
				this.redis.delete(key);
				throw new WrongCodeException();
			}
			boolean right = MessageDigest.isEqual(pending[0].getBytes(StandardCharsets.US_ASCII),
					codeHash.getBytes(StandardCharsets.US_ASCII));
			if (!right || !Boolean.TRUE.equals(this.redis.delete(key))) { // deleting it is what uses it up
				throw new WrongCodeException();
			}
			return pending;
		}
		catch (DataAccessException ex) {
			log.warn("Verification unavailable (Redis error): {}", ex.getClass().getSimpleName());
			throw new ServiceUnavailableException("The code can't be checked right now. Try again.");
		}
	}

	/** Generous, because many patients of a mobile network can share one address. */
	private void requireFewRequests(String clientIp) {
		if (!this.rateLimiter.tryAcquire("patient-public:ip:" + clientIp, this.settings.publicRequestsPerIpAndMinute(),
				Duration.ofMinutes(1))) {
			throw new TooManyRequestsException();
		}
	}

	private void requireWithinLimits(UUID hospitalId, String number, String clientIp) {
		// First, so that impatience doesn't use up the other limits.
		if (!this.rateLimiter.tryAcquire(cooldownKey(number), 1, this.settings.codeCooldown())) {
			throw new TooManyRequestsException();
		}
		if (!this.rateLimiter.tryAcquire("patient-code:ip:" + clientIp, this.settings.codesPerIp(),
				this.settings.codeWindow())
				|| !this.rateLimiter.tryAcquire("patient-code:phone:" + Sha256.hex(number), this.settings.codesPerPhone(),
						this.settings.codeWindow())
				|| !this.rateLimiter.tryAcquire("patient-code:phone-day:" + Sha256.hex(number),
						this.settings.codesPerPhoneAndDay(), Duration.ofDays(1))
				|| !this.rateLimiter.tryAcquire("patient-code:hospital:" + hospitalId,
						this.settings.codesPerHospitalAndHour(), Duration.ofHours(1))) {
			throw new TooManyRequestsException();
		}
		if (!this.rateLimiter.tryAcquire("patient-code:hospital-day:" + hospitalId,
				this.settings.codesPerHospitalAndDay(), Duration.ofDays(1))) {
			log.warn("Hospital {} has used up its verification codes for today", hospitalId);
			throw new TooManyRequestsException();
		}
	}

	private static String cooldownKey(String number) {
		return "patient-code:cooldown:" + Sha256.hex(number);
	}

	/** The last line lets phones offer the code on our own page, and on no other. */
	private static String text(Language language, String hospital, String code, String host) {
		return text(language, hospital, code) + "\n\n@" + host + " #" + code;
	}

	private static String text(Language language, String hospital, String code) {
		return switch (language) {
			case ENGLISH -> code + " is your code for " + hospital
					+ ". It is valid for 5 minutes. Don't share it with anyone.";
			case HINDI -> hospital + " के लिए आपका कोड " + code
					+ " है। यह 5 मिनट तक मान्य है। इसे किसी को न बताएँ।";
			case KANNADA -> hospital + " ಗಾಗಿ ನಿಮ್ಮ ಕೋಡ್ " + code
					+ ". ಇದು 5 ನಿಮಿಷ ಮಾನ್ಯ. ಇದನ್ನು ಯಾರಿಗೂ ಹೇಳಬೇಡಿ.";
		};
	}

	private static ResourceNotFoundException unavailable() {
		return new ResourceNotFoundException("Online chat for this hospital");
	}

	private static String key(UUID hospitalId, UUID id) {
		return PREFIX + hospitalId + ":" + id;
	}

	public record PatientAccess(String token, Duration validFor, UUID conversationId) {

		@Override
		public String toString() {
			return "PatientAccess[***]";
		}

	}

	/** The same answer for a wrong, expired or used code, and for one of another hospital. */
	public static class WrongCodeException extends InvalidRequestException {

		public WrongCodeException() {
			super("The code is wrong or no longer valid");
		}

	}

}
