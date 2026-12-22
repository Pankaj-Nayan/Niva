package com.niva.backend.receptionist.application;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.receptionist.application.PatientVerification.PatientAccess;
import com.niva.backend.receptionist.application.ReceptionistProperties.PatientChat;
import com.niva.backend.receptionist.domain.PatientDevice;
import com.niva.backend.receptionist.domain.PatientDeviceRepository;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.ResourceNotFoundException;
import com.niva.backend.shared.web.TooManyRequestsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps patients signed in on their own devices, so that they don't need a code for every visit.
 * <p>
 * The device holds a token that is exchanged for a new one at every use. Its first part names the
 * device. If the second part is neither the latest secret nor one whose successor was never used, there
 * are two copies, and the device is signed out: whoever has the phone can get a new code.
 */
@Service
public class PatientDevices {

	private static final Logger log = LoggerFactory.getLogger(PatientDevices.class);

	private static final int SECRET_BYTES = 32;

	private static final int MAX_PER_PHONE = 10;

	private final SecureRandom random = new SecureRandom();

	private final PatientDeviceRepository devices;

	private final ReceptionistChat chat;

	private final ServiceTokenIssuer tokens;

	private final RateLimiter rateLimiter;

	private final PatientChat settings;

	private final TransactionTemplate transactions;

	private final Clock clock;

	PatientDevices(PatientDeviceRepository devices, ReceptionistChat chat, ServiceTokenIssuer tokens,
			RateLimiter rateLimiter, ReceptionistProperties properties, TransactionTemplate transactions, Clock clock) {
		this.devices = devices;
		this.chat = chat;
		this.tokens = tokens;
		this.rateLimiter = rateLimiter;
		this.settings = properties.patientChat();
		this.transactions = transactions;
		this.clock = clock;
	}

	/** For a number that was verified just now. Runs in the hospital's scope. */
	@Transactional
	SignedIn remember(String verifiedPhone, String deviceName, Language language) {
		List<PatientDevice> known = this.devices.findByPhoneOrderByLastUsedAtDesc(verifiedPhone);
		if (known.size() >= MAX_PER_PHONE) {
			this.devices.deleteAll(known.subList(MAX_PER_PHONE - 1, known.size()));
		}
		String secret = secret();
		PatientDevice device = this.devices.save(PatientDevice.remember(verifiedPhone, deviceName, Sha256.hex(secret),
				this.clock.instant(), this.settings.rememberFor()));
		ReceptionistSession session = this.chat.startForPatient(verifiedPhone, language, device.getId());
		device.continueWith(session.getId());
		return signedIn(device, secret, session);
	}

	/**
	 * Exchanges the device's token. Goes on with the latest conversation if it is still open.
	 * @return empty if the token isn't valid, for whatever reason
	 */
	public Optional<SignedIn> resume(UUID hospitalId, String deviceToken, Language language, boolean newConversation) {
		DeviceToken presented = DeviceToken.parse(deviceToken);
		if (presented == null) {
			return Optional.empty();
		}
		return TenantContext.callAs(TenantScope.hospital(hospitalId),
				() -> this.transactions.execute(status -> resume(presented, language, newConversation)));
	}

	private Optional<SignedIn> resume(DeviceToken presented, Language language, boolean newConversation) {
		PatientDevice device = this.devices.findForUpdate(presented.deviceId()).orElse(null);
		Instant now = this.clock.instant();
		if (device == null || device.isExpired(now)) {
			return Optional.empty();
		}
		String hash = Sha256.hex(presented.secret());
		if (!device.accepts(hash)) {
			log.warn("An old or wrong token was used for patient device {}: signed out", device.getId());
			this.devices.delete(device);
			return Optional.empty();
		}
		String secret = secret();
		device.rotate(hash, Sha256.hex(secret), now, this.settings.rememberFor());
		ReceptionistSession session = this.chat.continueForPatient(device, language, newConversation);
		device.continueWith(session.getId());
		return Optional.of(signedIn(device, secret, session));
	}

	/** Signs out the device that holds the token. Unknown tokens are ignored. */
	public void forget(UUID hospitalId, String deviceToken) {
		DeviceToken presented = DeviceToken.parse(deviceToken);
		if (presented != null) {
			TenantContext.runAs(TenantScope.hospital(hospitalId),
					() -> this.transactions.executeWithoutResult(status -> this.devices.findForUpdate(presented.deviceId())
						.filter(device -> device.accepts(Sha256.hex(presented.secret())))
						.ifPresent(this.devices::delete)));
		}
	}

	/** Where the patient of this conversation is signed in, the latest use first. */
	@Transactional(readOnly = true)
	public List<MyDevice> list(UUID sessionId) {
		ReceptionistSession session = access(sessionId);
		Instant now = this.clock.instant();
		return this.devices.findByPhoneOrderByLastUsedAtDesc(session.getVerifiedPhone())
			.stream()
			.filter(device -> !device.isExpired(now))
			.map(device -> new MyDevice(device.getId(), device.getName(), device.getCreatedAt(), device.getLastUsedAt(),
					device.getId().equals(session.getDeviceId())))
			.toList();
	}

	@Transactional
	public void remove(UUID sessionId, UUID deviceId) {
		ReceptionistSession session = access(sessionId);
		PatientDevice device = this.devices.findForUpdate(deviceId)
			.filter(found -> found.getPhone().equals(session.getVerifiedPhone()))
			.orElseThrow(() -> new ResourceNotFoundException("Device"));
		this.devices.delete(device);
		log.info("Patient session {} signed out device {}", sessionId, deviceId);
	}

	@Scheduled(cron = "${niva.receptionist.device-cleanup-cron:0 25 3 * * *}", zone = "UTC")
	@Transactional
	public int purgeExpired() {
		return this.devices.deleteExpired(this.clock.instant());
	}

	private ReceptionistSession access(UUID sessionId) {
		if (!this.rateLimiter.tryAcquire("my-care:" + sessionId, this.settings.requestsPerMinute(),
				Duration.ofMinutes(1))) {
			throw new TooManyRequestsException();
		}
		return this.chat.requirePatientAccess(sessionId);
	}

	private SignedIn signedIn(PatientDevice device, String secret, ReceptionistSession session) {
		return new SignedIn(
				// From the scope: a conversation saved just now has no hospital yet until it is flushed.
				new PatientAccess(this.tokens.patientToken(TenantContext.requireHospitalId(), session.getId()),
						this.settings.tokenTtl(), session.getId()),
				device.getId() + "." + secret, this.settings.rememberFor());
	}

	private String secret() {
		byte[] bytes = new byte[SECRET_BYTES];
		this.random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private record DeviceToken(UUID deviceId, String secret) {

		static DeviceToken parse(String token) {
			String[] parts = token.split("\\.", 2);
			try {
				return (parts.length == 2) ? new DeviceToken(UUID.fromString(parts[0]), parts[1]) : null;
			}
			catch (IllegalArgumentException ex) {
				return null;
			}
		}

		@Override
		public String toString() {
			return "DeviceToken[***]";
		}

	}

	/** @param deviceToken null if the device isn't remembered */
	public record SignedIn(PatientAccess access, String deviceToken, Duration rememberedFor) {

		@Override
		public String toString() {
			return "SignedIn[***]";
		}

	}

	public record MyDevice(UUID id, String name, Instant signedInAt, Instant lastUsedAt, boolean current) {
	}

}
