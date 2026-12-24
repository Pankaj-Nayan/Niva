package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.notification.ChatReplies;
import com.niva.backend.notification.WhatsAppOptIns;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.receptionist.application.ReceptionistChat.ChatTurn;
import com.niva.backend.receptionist.application.ReceptionistProperties.PatientChat;
import com.niva.backend.receptionist.domain.InboxMessage;
import com.niva.backend.receptionist.domain.InboxMessageRepository;
import com.niva.backend.receptionist.domain.MessengerChat;
import com.niva.backend.receptionist.domain.MessengerChatRepository;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.SessionMedium;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.ApiException;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.ServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Conversations that patients start on WhatsApp or Telegram. Webhooks only store a message; a scheduled worker answers
 * it through the same assistant as on the website, then forgets its text. A user's messages reach the assistant only
 * after they agreed to its notice in the chat. On Telegram, the assistant reaches appointments only once the user
 * shared their own number with the button; WhatsApp has verified the sender's number already.
 */
@Service
public class MessengerConversations {

	private static final Logger log = LoggerFactory.getLogger(MessengerConversations.class);

	private static final int BATCH_SIZE = 20;

	/** Longer than an answer can take. */
	private static final Duration LEASE = Duration.ofMinutes(3);

	private static final Duration RETRY_DELAY = Duration.ofSeconds(20);

	private static final int MAX_ATTEMPTS = 3;

	/** WhatsApp takes 1600 characters, Telegram 4096. */
	private static final int MAX_REPLY = 1500;

	/** The website's chat takes as much. */
	static final int MAX_TEXT = 2000;

	private static final String START_COMMAND = "/start";

	private final InboxMessageRepository inbox;

	private final MessengerChatRepository chats;

	private final ReceptionistChat chat;

	private final ChatReplies replies;

	private final WhatsAppOptIns whatsAppOptIns;

	private final PatientDirectory patients;

	private final HospitalDirectory hospitals;

	private final RateLimiter rateLimiter;

	private final ReceptionistProperties properties;

	private final TransactionTemplate transactions;

	private final Clock clock;

	MessengerConversations(InboxMessageRepository inbox, MessengerChatRepository chats, ReceptionistChat chat,
			ChatReplies replies, WhatsAppOptIns whatsAppOptIns, PatientDirectory patients, HospitalDirectory hospitals,
			RateLimiter rateLimiter, ReceptionistProperties properties, TransactionTemplate transactions, Clock clock) {
		this.inbox = inbox;
		this.chats = chats;
		this.chat = chat;
		this.replies = replies;
		this.whatsAppOptIns = whatsAppOptIns;
		this.patients = patients;
		this.hospitals = hospitals;
		this.rateLimiter = rateLimiter;
		this.properties = properties;
		this.transactions = transactions;
		this.clock = clock;
	}

	/**
	 * A message as a provider delivered it, in the scope of its hospital.
	 * @param address WhatsApp: the sender's number, E.164; Telegram: the chat id
	 * @param providerMessageId the same message delivered twice is answered once
	 * @param kind CONTACT: Telegram checked that the number is the sender's own; content null if it is not
	 * @param languageHint the language of the user's app, or null
	 */
	public record Incoming(SessionMedium medium, String address, String providerMessageId, InboxMessage.Kind kind,
			String content, Language languageHint) {

		@Override
		public String toString() {
			return "Incoming[" + this.medium + ", " + this.kind + "]";
		}

	}

	/** Stores the message to be answered soon. @return false if it came before */
	public boolean receive(Incoming incoming) {
		if (incoming.medium() == SessionMedium.WEB) {
			throw new IllegalArgumentException("Not a messenger");
		}
		String content = (incoming.content() == null) ? null
				: incoming.content().substring(0, Math.min(incoming.content().length(), MAX_TEXT));
		try {
			return store(incoming, content);
		}
		catch (DataIntegrityViolationException ex) {
			// Two messages opened the chat at the same time: now it exists. A repeat is found as such.
			try {
				return store(incoming, content);
			}
			catch (DataIntegrityViolationException again) {
				return false; // the same message twice at the same time
			}
		}
	}

	private boolean store(Incoming incoming, String content) {
		return Boolean.TRUE.equals(this.transactions.execute(status -> {
			Instant now = this.clock.instant();
			MessengerChat chat = chatOf(incoming, now);
			if (this.inbox.existsByChatIdAndProviderMessageId(chat.getId(), incoming.providerMessageId())) {
				return false;
			}
			chat.received(now);
			this.inbox.saveAndFlush(InboxMessage.received(chat.getId(), incoming.providerMessageId(),
					incoming.kind(), content, now));
			return true;
		}));
	}

	private MessengerChat chatOf(Incoming incoming, Instant now) {
		String key = chatKey(incoming.medium(), incoming.address());
		return this.chats.findByMediumAndChatKey(incoming.medium(), key).orElseGet(() -> {
			boolean whatsApp = incoming.medium() == SessionMedium.WHATSAPP;
			Language language = Optional.ofNullable(incoming.languageHint())
				.orElseGet(() -> this.chat.settings().getLanguage());
			return this.chats.saveAndFlush(MessengerChat.open(incoming.medium(), key, incoming.address(),
					whatsApp ? incoming.address() : null, whatsApp ? Sha256.hex(incoming.address()) : null, language,
					now));
		});
	}

	/** Telegram's language_code, such as {@code hi}, if Niva speaks it. */
	public static Language languageOf(String code) {
		return MessengerTexts.ofCode(code).orElse(null);
	}

	static String chatKey(SessionMedium medium, String address) {
		return Sha256.hex(medium + ":" + address);
	}

	@Scheduled(fixedDelayString = "${niva.receptionist.messengers.poll-interval:2s}")
	public void answerDue() {
		List<InboxMessage> batch;
		do {
			batch = claimBatch();
			batch.forEach(claimed -> TenantContext.runAs(TenantScope.hospital(claimed.getHospitalId()), () -> {
				try {
					answer(claimed);
				}
				catch (RuntimeException ex) {
					log.error("Message {} could not be answered: {}", claimed.getId(), ex.getClass().getSimpleName());
					finish(claimed.getId(), message -> message.failed(this.clock.instant()));
				}
			}));
		}
		while (batch.size() == BATCH_SIZE);
	}

	/** Answered messages hold no text; they are kept a day against repeats. Quiet chats go after the retention. */
	@Scheduled(cron = "${niva.receptionist.messengers.cleanup-cron:0 50 3 * * *}", zone = "UTC")
	public void purge() {
		Instant now = this.clock.instant();
		TenantContext.runAs(TenantScope.platformWide(), () -> this.transactions.executeWithoutResult(status -> {
			this.inbox.deleteFinishedBefore(now.minus(Duration.ofDays(1)));
			this.chats.deleteQuietSince(now.minus(this.properties.messengers().chatRetention()));
		}));
	}

	/** Messages of one chat are answered in order: a later one waits while an earlier one is pending. */
	private List<InboxMessage> claimBatch() {
		return TenantContext.callAs(TenantScope.platformWide(), () -> this.transactions.execute(status -> {
			Instant now = this.clock.instant();
			List<InboxMessage> due = this.inbox.findDueForUpdate(InboxMessage.Status.PENDING, now, Limit.of(BATCH_SIZE))
				.stream()
				.filter(message -> !this.inbox.hasEarlier(message.getChatId(), InboxMessage.Status.PENDING,
						message.getReceivedAt()))
				.toList();
			due.forEach(message -> message.claim(now.plus(LEASE)));
			return due;
		}));
	}

	private void answer(InboxMessage claimed) {
		MessengerChat chat = this.transactions.execute(status -> this.chats.findById(claimed.getChatId()))
			.orElse(null);
		if (chat == null) {
			finish(claimed.getId(), message -> message.done(this.clock.instant())); // erased meanwhile
			return;
		}
		Language language = chat.getLanguage();
		String text = (claimed.getContent() == null) ? "" : claimed.getContent().strip();
		if (claimed.getKind() == InboxMessage.Kind.CONTACT) {
			shared(chat, claimed.getContent());
		}
		else if (text.isEmpty()) {
			reply(chat, MessengerTexts.textOnly(language));
		}
		else if (MessengerTexts.language(text).isPresent()) {
			Language chosen = MessengerTexts.language(text).get();
			MessengerChat changed = updateChat(chat.getId(), current -> current.speaks(chosen));
			reply(changed, changed.hasAgreed() ? MessengerTexts.languageChanged(chosen)
					: notice(chosen));
		}
		else if (MessengerTexts.isStop(text)) {
			stop(chat);
		}
		else if (!chat.hasAgreed()) {
			if (MessengerTexts.isYes(text)) {
				MessengerChat agreed = updateChat(chat.getId(), current -> current.agreed(this.clock.instant()));
				reply(agreed, MessengerTexts.agreed(language) + sharePrompt(agreed));
			}
			else {
				reply(chat, notice(language)); // the message itself doesn't reach the assistant
			}
		}
		else if (START_COMMAND.equalsIgnoreCase(text)) {
			reply(chat, MessengerTexts.agreed(language) + sharePrompt(chat));
		}
		else if (!askAssistant(chat, claimed, text)) {
			return; // tried again later
		}
		finish(claimed.getId(), message -> message.done(this.clock.instant()));
	}

	/** @return false if the message is to be tried again */
	private boolean askAssistant(MessengerChat chat, InboxMessage claimed, String text) {
		Language language = chat.getLanguage();
		if (!this.chat.isOpenOnMessengers()) {
			reply(chat, MessengerTexts.unavailable(language));
			return true;
		}
		if (claimed.getAttempts() == 1 && !withinLimits(chat)) {
			reply(chat, MessengerTexts.tooMany(language));
			return true;
		}
		UUID sessionId = currentSession(chat);
		if (this.chat.get(sessionId).getStatus() == SessionStatus.HANDOFF) {
			reply(chat, MessengerTexts.handedOff(language));
			return true;
		}
		ChatTurn turn;
		try {
			turn = this.chat.sendFromMessenger(sessionId, text);
		}
		catch (ServiceUnavailableException | ConflictException ex) {
			if (this.chat.get(sessionId).getStatus() == SessionStatus.HANDOFF) {
				reply(chat, MessengerTexts.handedOff(language));
				return true;
			}
			if (claimed.getAttempts() < MAX_ATTEMPTS) {
				finish(claimed.getId(), message -> message.retryAfter(RETRY_DELAY, this.clock.instant()));
				return false;
			}
			reply(chat, MessengerTexts.failed(language));
			return true;
		}
		catch (ApiException ex) {
			reply(chat, MessengerTexts.failed(language));
			return true;
		}
		reply(chat, turn.reply());
		return true;
	}

	private boolean withinLimits(MessengerChat chat) {
		PatientChat limits = this.properties.patientChat();
		UUID hospitalId = TenantContext.requireHospitalId();
		return this.rateLimiter.tryAcquire("messenger-chat:" + chat.getId(), limits.messagesPerMinute(),
				Duration.ofMinutes(1))
				&& (chat.getPhoneHash() == null || this.rateLimiter.tryAcquire(
						"patient-chat-phone:" + chat.getPhoneHash(), limits.messagesPerPhoneAndHour(),
						Duration.ofHours(1)))
				&& this.rateLimiter.tryAcquire("patient-chat-hospital:" + hospitalId,
						limits.messagesPerHospitalAndHour(), Duration.ofHours(1));
	}

	/** The chat's conversation if it can go on, or else a new one. */
	private UUID currentSession(MessengerChat chat) {
		if (chat.getSessionId() != null && this.chat.canContinue(chat.getSessionId())) {
			return chat.getSessionId();
		}
		return this.transactions.execute(status -> {
			MessengerChat current = this.chats.findById(chat.getId()).orElseThrow();
			ReceptionistSession session = this.chat.startOnMessenger(current.getMedium(), current.getVerifiedPhone(),
					current.getLanguage(), current.getConsentedAt());
			current.continues(session.getId());
			return session.getId();
		});
	}

	/** @param phone null if the user shared a number that is not their own */
	private void shared(MessengerChat chat, String phone) {
		Language language = chat.getLanguage();
		String normalized = null;
		if (phone != null && chat.getMedium() == SessionMedium.TELEGRAM) {
			try {
				normalized = this.patients.normalizePhone(phone.startsWith("+") ? phone : "+" + phone);
			}
			catch (ApiException ex) {
				normalized = null;
			}
		}
		if (normalized == null) {
			reply(chat, MessengerTexts.shareYourOwn(language));
			return;
		}
		String verified = normalized;
		UUID previous = chat.getSessionId();
		MessengerChat updated = updateChat(chat.getId(), current -> current.verified(verified, Sha256.hex(verified)));
		endIfOpen(previous); // it had no number: the next message starts one that has
		reply(updated, updated.hasAgreed() ? MessengerTexts.numberConfirmed(language) : notice(language));
	}

	private void stop(MessengerChat chat) {
		UUID previous = chat.getSessionId();
		MessengerChat stopped = updateChat(chat.getId(), MessengerChat::stopped);
		endIfOpen(previous);
		boolean whatsApp = chat.getMedium() == SessionMedium.WHATSAPP;
		if (whatsApp) {
			this.whatsAppOptIns.optOut(chat.getVerifiedPhone());
		}
		reply(stopped, MessengerTexts.stopped(chat.getLanguage(), whatsApp));
	}

	private void endIfOpen(UUID sessionId) {
		if (sessionId != null && this.chat.get(sessionId).getStatus() == SessionStatus.ACTIVE) {
			this.chat.end(sessionId); // a handoff stays for staff
		}
	}

	private String notice(Language language) {
		return MessengerTexts.notice(language, this.hospitals.current().name());
	}

	/** Telegram, until the user shared their number. */
	private static String sharePrompt(MessengerChat chat) {
		return needsNumber(chat) ? " " + MessengerTexts.shareToReachAppointments(chat.getLanguage()) : "";
	}

	private static boolean needsNumber(MessengerChat chat) {
		return chat.getMedium() == SessionMedium.TELEGRAM && chat.getVerifiedPhone() == null && chat.hasAgreed();
	}

	/** A reply that can't be sent is lost: the message is not answered again, the assistant would repeat itself. */
	private void reply(MessengerChat chat, String text) {
		String shortened = (text.length() > MAX_REPLY) ? text.substring(0, MAX_REPLY - 1) + "…" : text;
		try {
			if (chat.getMedium() == SessionMedium.WHATSAPP) {
				this.replies.whatsApp(chat.getAddress(), shortened);
			}
			else {
				this.replies.telegram(chat.getAddress(), shortened,
						needsNumber(chat) ? MessengerTexts.shareButton(chat.getLanguage()) : null);
			}
		}
		catch (RuntimeException ex) {
			log.warn("A reply in chat {} could not be sent: {}", chat.getId(), ex.getClass().getSimpleName());
		}
	}

	private MessengerChat updateChat(UUID chatId, Consumer<MessengerChat> change) {
		return this.transactions.execute(status -> {
			MessengerChat current = this.chats.findById(chatId).orElseThrow();
			change.accept(current);
			return current;
		});
	}

	private void finish(UUID messageId, Consumer<InboxMessage> change) {
		this.transactions.executeWithoutResult(status -> this.inbox.findById(messageId).ifPresent(change));
	}

}
