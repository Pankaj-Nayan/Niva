package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.receptionist.application.AiReceptionistClient.AiReply;
import com.niva.backend.receptionist.application.ReceptionistProperties.PatientChat;
import com.niva.backend.receptionist.domain.Consent;
import com.niva.backend.receptionist.domain.ConsentRepository;
import com.niva.backend.receptionist.domain.MessageAuthor;
import com.niva.backend.receptionist.domain.MessageSource;
import com.niva.backend.receptionist.domain.PatientDevice;
import com.niva.backend.receptionist.domain.PatientDeviceRepository;
import com.niva.backend.receptionist.domain.ReceptionistMessage;
import com.niva.backend.receptionist.domain.ReceptionistMessageRepository;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.ReceptionistSessionRepository;
import com.niva.backend.receptionist.domain.ReceptionistSettings;
import com.niva.backend.receptionist.domain.ReceptionistSettingsRepository;
import com.niva.backend.receptionist.domain.SessionChannel;
import com.niva.backend.receptionist.domain.SessionMedium;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.receptionist.domain.Urgency;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;
import com.niva.backend.shared.web.ServiceUnavailableException;
import com.niva.backend.shared.web.TooManyRequestsException;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Conversations with the AI receptionist: sessions, transcripts and the hospital's settings. */
@Service
public class ReceptionistChat {

	private final ReceptionistSessionRepository sessions;

	private final ReceptionistMessageRepository messages;

	private final ConsentRepository consents;

	private final PatientDeviceRepository devices;

	private final ReceptionistSettingsRepository settings;

	private final HospitalDirectory hospitals;

	private final AiReceptionistClient ai;

	private final RateLimiter rateLimiter;

	private final ReceptionistProperties properties;

	private final TransactionTemplate transactions;

	private final ApplicationEventPublisher events;

	private final CareQueue care;

	private final Clock clock;

	ReceptionistChat(ReceptionistSessionRepository sessions, ReceptionistMessageRepository messages,
			ConsentRepository consents, PatientDeviceRepository devices, ReceptionistSettingsRepository settings, HospitalDirectory hospitals,
			AiReceptionistClient ai, RateLimiter rateLimiter, ReceptionistProperties properties, TransactionTemplate transactions,
			ApplicationEventPublisher events, CareQueue care, Clock clock) {
		this.sessions = sessions;
		this.messages = messages;
		this.consents = consents;
		this.devices = devices;
		this.settings = settings;
		this.hospitals = hospitals;
		this.ai = ai;
		this.rateLimiter = rateLimiter;
		this.properties = properties;
		this.transactions = transactions;
		this.events = events;
		this.care = care;
		this.clock = clock;
	}

	/**
	 * For a caller who agreed to the AI. The user asked them.
	 * @param language null for the hospital's default
	 */
	@Transactional
	public ReceptionistSession start(UUID userId, Language language) {
		ReceptionistSettings current = requireEnabled();
		ReceptionistSession session = this.sessions.saveAndFlush(ReceptionistSession.start(userId,
				(language != null) ? language : current.getLanguage(), this.clock.instant()));
		this.consents.save(Consent.of(session, this.clock.instant()));
		return session;
	}

	/** Not transactional: an answer can take many seconds and must not hold a connection. */
	public ChatTurn send(UUID userId, UUID sessionId, String text) {
		if (!this.rateLimiter.tryAcquire("receptionist-chat:" + userId, this.properties.messagesPerMinute(),
				Duration.ofMinutes(1))) {
			throw new TooManyRequestsException();
		}
		requireEnabled();
		ReceptionistSession session = get(sessionId);
		if (session.getChannel() != SessionChannel.STAFF) {
			throw new ConflictException("This conversation belongs to a patient");
		}
		return answer(session, text);
	}

	/** Whether patients can chat with the current hospital on its website. */
	@Transactional(readOnly = true)
	public boolean isOpenToPatients() {
		ReceptionistSettings current = settings();
		return this.hospitals.current().active() && current.isEnabled() && current.isWidgetEnabled();
	}

	/** @param verifiedPhone the caller has proven that this number is theirs */
	@Transactional
	public ReceptionistSession startForPatient(String verifiedPhone, Language language) {
		return startForPatient(verifiedPhone, language, null);
	}

	@Transactional
	ReceptionistSession startForPatient(String verifiedPhone, Language language, UUID deviceId) {
		return this.sessions
			.save(ReceptionistSession.startForPatient(verifiedPhone, language, deviceId, this.clock.instant()));
	}

	/** Whether the assistant answers on WhatsApp and Telegram. The widget's own switch doesn't matter there. */
	@Transactional(readOnly = true)
	boolean isOpenOnMessengers() {
		return this.hospitals.current().active() && settings().isEnabled();
	}

	/** @param verifiedPhone null on Telegram until the user shared it */
	@Transactional
	ReceptionistSession startOnMessenger(SessionMedium medium, String verifiedPhone, Language language,
			Instant agreedAt) {
		ReceptionistSession session = this.sessions
			.save(ReceptionistSession.startOnMessenger(medium, verifiedPhone, language, this.clock.instant()));
		this.consents.save(Consent.onMessenger(session, agreedAt));
		return session;
	}

	/** Whether the conversation can take another message. */
	@Transactional(readOnly = true)
	boolean canContinue(UUID sessionId) {
		return this.sessions.findOne(sessionId)
			.filter(session -> session.getStatus() != SessionStatus.ENDED)
			.filter(session -> session.getStatus() == SessionStatus.HANDOFF
					|| !session.isIdle(this.properties.sessionIdle(), this.clock.instant()))
			.isPresent();
	}

	/** Rate limits are the caller's: see {@link MessengerConversations}. */
	ChatTurn sendFromMessenger(UUID sessionId, String text) {
		return answer(getOfPatient(sessionId), text);
	}

	/** The latest conversation on the device if it can go on, or else a new one. */
	@Transactional
	ReceptionistSession continueForPatient(PatientDevice device, Language language, boolean newConversation) {
		Instant now = this.clock.instant();
		ReceptionistSession latest = (device.getSessionId() != null)
				? this.sessions.findOne(device.getSessionId()).orElse(null) : null;
		if (latest != null && latest.getStatus() != SessionStatus.ENDED) {
			boolean otherLanguage = latest.getMessageCount() == 0 && latest.getLanguage() != language;
			if (!newConversation && !otherLanguage && latest.getVerifiedPhone() != null
					&& !latest.isIdle(this.properties.sessionIdle(), now)) {
				return latest;
			}
			if (latest.getStatus() == SessionStatus.ACTIVE) { // staff still have to see a handoff
				latest.end(now);
			}
		}
		return startForPatient(device.getPhone(), language, device.getId());
	}

	/** What a patient sees again after coming back to the page. */
	@Transactional(readOnly = true)
	public PatientConversation conversationOfPatient(UUID sessionId) {
		ReceptionistSession session = requirePatientAccess(sessionId);
		return new PatientConversation(session.getLanguage(), session.getStatus(), consent(sessionId).isPresent(),
				transcript(sessionId));
	}

	/**
	 * The patient agrees that an AI answers. Without it they can still manage their appointments.
	 * @param noticeVersion of the text the patient has read
	 */
	@Transactional
	public void agree(UUID sessionId, String noticeVersion) {
		if (!Consent.CURRENT_NOTICE.equals(noticeVersion)) {
			throw new InvalidRequestException("The notice has changed. Reload the page and read it again.");
		}
		ReceptionistSession session = requirePatientAccess(sessionId);
		if (consent(sessionId).isEmpty()) {
			this.consents.save(Consent.of(session, this.clock.instant()));
		}
	}

	@Transactional(readOnly = true)
	public Optional<Consent> consent(UUID sessionId) {
		return this.consents.findBySessionId(sessionId);
	}

	public ChatTurn sendFromPatient(UUID sessionId, String text) {
		if (!isOpenToPatients()) {
			throw new ConflictException("Online chat is not available right now");
		}
		PatientChat limits = this.properties.patientChat();
		UUID hospitalId = TenantContext.requireHospitalId();
		if (!this.rateLimiter.tryAcquire("patient-chat:" + sessionId, limits.messagesPerMinute(), Duration.ofMinutes(1))) {
			throw new TooManyRequestsException();
		}
		ReceptionistSession session = getOfPatient(sessionId);
		requireSignedInDevice(session);
		if (consent(sessionId).isEmpty()) {
			throw new ConflictException("Agree to the automatic assistant first");
		}
		// Only what reaches the assistant counts for the hospital.
		if (session.getStatus() == SessionStatus.ACTIVE
				&& (!this.rateLimiter.tryAcquire("patient-chat-phone:" + Sha256.hex(session.getVerifiedPhone()),
						limits.messagesPerPhoneAndHour(), Duration.ofHours(1))
						|| !this.rateLimiter.tryAcquire("patient-chat-hospital:" + hospitalId,
								limits.messagesPerHospitalAndHour(), Duration.ofHours(1)))) {
			throw new TooManyRequestsException();
		}
		return answer(session, text);
	}

	public void endByPatient(UUID sessionId) {
		if (getOfPatient(sessionId).getStatus() == SessionStatus.ACTIVE) { // staff still have to see a handoff
			end(sessionId);
		}
	}

	/** The conversation, as long as it gives the patient access to their appointments. */
	@Transactional(readOnly = true)
	public ReceptionistSession requirePatientAccess(UUID sessionId) {
		if (!isOpenToPatients()) {
			throw new ConflictException("Online access is not available right now");
		}
		ReceptionistSession session = getOfPatient(sessionId);
		// A patient who stays signed in doesn't lose their appointments because a conversation is over.
		boolean over = session.getStatus() == SessionStatus.ENDED && session.getDeviceId() == null;
		if (over || session.getVerifiedPhone() == null) {
			throw new ConflictException("This session has ended. Verify the phone number again.");
		}
		requireSignedInDevice(session);
		return session;
	}

	/** On every request, so that signing out a device works at once and not when its token expires. */
	private void requireSignedInDevice(ReceptionistSession session) {
		if (session.getDeviceId() != null && !this.devices.isSignedIn(session.getDeviceId(), this.clock.instant())) {
			throw new ConflictException("This device was signed out. Verify the phone number again.");
		}
	}

	private ReceptionistSession getOfPatient(UUID sessionId) {
		ReceptionistSession session = get(sessionId);
		if (session.getChannel() != SessionChannel.PATIENT) {
			throw new ResourceNotFoundException("Conversation");
		}
		return session;
	}

	private ChatTurn answer(ReceptionistSession session, String text) {
		UUID sessionId = session.getId();
		if (session.getStatus() == SessionStatus.HANDOFF) {
			throw new ConflictException("This conversation was handed over to staff");
		}
		if (session.getStatus() == SessionStatus.ENDED
				|| session.isIdle(this.properties.sessionIdle(), this.clock.instant())) {
			end(sessionId);
			throw new ConflictException("This conversation has ended. Start a new one.");
		}
		Instant received = this.clock.instant();
		AiReply reply = ask(session, text);
		return this.transactions.execute(status -> record(sessionId, text, received, reply));
	}

	/**
	 * If the assistant fails, a patient who proved their number is handed to staff, who call back. Staff typing
	 * for a caller see the error, and so does a caller nobody could call back.
	 */
	private AiReply ask(ReceptionistSession session, String text) {
		try {
			return this.ai.chat(session, text);
		}
		catch (ServiceUnavailableException ex) {
			if (session.getChannel() != SessionChannel.PATIENT || session.getVerifiedPhone() == null) {
				throw ex;
			}
			return AssistantDown.reply(session.getLanguage());
		}
	}

	@Transactional(readOnly = true)
	public ReceptionistSession get(UUID sessionId) {
		return this.sessions.findOne(sessionId).orElseThrow(() -> new ResourceNotFoundException("Conversation"));
	}

	@Transactional(readOnly = true)
	public Page<ReceptionistSession> list(SessionStatus status, Pageable pageable) {
		return this.sessions.search(status, pageable);
	}

	@Transactional(readOnly = true)
	public List<ReceptionistMessage> transcript(UUID sessionId) {
		return this.messages.findBySessionIdOrderByPosition(get(sessionId).getId());
	}

	/** Also marks a handed-over conversation as dealt with. */
	public ReceptionistSession end(UUID sessionId) {
		return this.transactions.execute(status -> {
			ReceptionistSession session = get(sessionId);
			boolean open = session.getStatus() != SessionStatus.ENDED;
			session.end(this.clock.instant());
			if (open && session.getUrgency() != Urgency.NONE) {
				changed(session);
			}
			if (open) {
				active(session);
			}
			return session;
		});
	}

	/** Conversations going on now, on every channel: the latest first. */
	@Transactional(readOnly = true)
	public List<ReceptionistSession> ongoing(int limit) {
		return this.sessions.findOngoing(this.clock.instant().minus(this.properties.sessionIdle()),
				Pageable.ofSize(limit));
	}

	/** Open conversations that sound urgent, the most urgent first. */
	@Transactional(readOnly = true)
	public List<ReceptionistSession> urgent(int limit) {
		return this.sessions.findOpenUrgent(Pageable.ofSize(limit));
	}

	/** The assistant stops; the member of staff answers the caller. 409 if somebody else was quicker. */
	@Transactional
	public ReceptionistSession takeOver(UUID sessionId, UUID userId) {
		ReceptionistSession session = get(sessionId);
		if (session.getStatus() == SessionStatus.ENDED) {
			throw new ConflictException("This conversation has ended");
		}
		if (session.getTakenOverBy() != null && !session.getTakenOverBy().equals(userId)) {
			throw new ConflictException("Somebody else has already taken over this conversation");
		}
		if (session.takeOver(userId, this.clock.instant())) {
			changed(session);
			active(session);
		}
		this.care.conversationTakenOver(sessionId, userId);
		return session;
	}

	/** Staff are told after the commit, see {@link UrgentAlerts}. Carries no personal data. */
	private void changed(ReceptionistSession session) {
		this.events.publishEvent(new UrgentConversationChanged(session.getHospitalId(), session.getId(),
				session.getUrgency(), session.getStatus()));
	}

	@Transactional(readOnly = true)
	public ReceptionistSettings settings() {
		return this.settings.findCurrent()
			.orElseGet(() -> ReceptionistSettings.defaults(this.hospitals.current().language()));
	}

	@Transactional
	public ReceptionistSettings updateSettings(boolean enabled, boolean widgetEnabled, Language language, int retentionDays) {
		ReceptionistSettings current = settings();
		current.update(enabled, widgetEnabled, language, retentionDays, this.clock.instant());
		return this.settings.save(current);
	}

	@Scheduled(cron = "${niva.receptionist.cleanup-cron:0 15 3 * * *}", zone = "UTC")
	@Transactional
	public int purgeExpiredTranscripts() {
		this.sessions.forgetExpiredPhones(ReceptionistSettings.DEFAULT_RETENTION_DAYS, this.clock.instant());
		return this.messages.deleteExpired(ReceptionistSettings.DEFAULT_RETENTION_DAYS, this.clock.instant());
	}

	/** The front desk is told after the commit, see {@link LiveConversations}. Carries no personal data. */
	private void active(ReceptionistSession session) {
		this.events.publishEvent(new ConversationActivity(session.getHospitalId(), session.getId(),
				session.getStatus()));
	}

	private ChatTurn record(UUID sessionId, String text, Instant received, AiReply reply) {
		ReceptionistSession session = get(sessionId);
		Instant now = this.clock.instant();
		session.detected(reply.intent());
		if (reply.handoff()) {
			session.handOff((reply.handoffReason() != null) ? reply.handoffReason() : "Not specified");
		}
		if (session.raiseUrgency(Urgency.parse(reply.urgency()), reply.urgencySigns(), reply.urgencySummary(), now)) {
			changed(session);
			this.care.urgencyRose(session, now);
		}
		ReceptionistMessage question = ReceptionistMessage.of(session, MessageAuthor.CALLER, text, null,
				received);
		ReceptionistMessage answer = ReceptionistMessage.of(session, MessageAuthor.ASSISTANT, reply.reply(),
				reply.source(), now);
		if (settings().getTranscriptRetentionDays() > 0) {
			this.messages.saveAll(List.of(question, answer));
		}
		active(session);
		return new ChatTurn(reply.reply(), reply.intent(), reply.awaitingConfirmation(), session.getStatus(),
				(reply.action() != null) ? reply.action().appointmentId() : null, reply.source(), session.getUrgency());
	}

	private ReceptionistSettings requireEnabled() {
		ReceptionistSettings current = settings();
		if (!current.isEnabled()) {
			throw new ConflictException("The AI receptionist is switched off for this hospital");
		}
		return current;
	}

	public record PatientConversation(Language language, SessionStatus status, boolean agreed,
			List<ReceptionistMessage> messages) {

		@Override
		public String toString() {
			return "PatientConversation[***]";
		}

	}

	/**
	 * @param changedAppointmentId the appointment booked, moved or cancelled in this turn, or null
	 * @param source where a fact about the hospital comes from, or null
	 */
	public record ChatTurn(String reply, String intent, boolean awaitingConfirmation, SessionStatus status,
			UUID changedAppointmentId, MessageSource source, Urgency urgency) {

		@Override
		public String toString() {
			return "ChatTurn[intent=" + this.intent + "]";
		}

	}

}
