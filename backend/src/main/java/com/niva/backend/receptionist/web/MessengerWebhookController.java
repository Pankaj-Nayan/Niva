package com.niva.backend.receptionist.web;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.notification.MessagingChannels;
import com.niva.backend.notification.TwilioWebhooks;
import com.niva.backend.receptionist.application.MessengerConversations;
import com.niva.backend.receptionist.application.MessengerConversations.Incoming;
import com.niva.backend.receptionist.domain.InboxMessage;
import com.niva.backend.receptionist.domain.SessionMedium;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import io.swagger.v3.oas.annotations.Hidden;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Where Twilio and Telegram deliver what patients write. Each request is checked with its signature or secret, stored,
 * and answered later by {@link MessengerConversations}; nothing waits for the assistant here.
 */
@RestController
@Hidden // for Twilio and Telegram, not API clients; see docs/deployment.md
class MessengerWebhookController {

	static final String TWILIO_PATH = "/api/v1/webhooks/twilio/whatsapp";

	private static final Logger log = LoggerFactory.getLogger(MessengerWebhookController.class);

	private static final String WHATSAPP_PREFIX = "whatsapp:";

	/** Twilio expects TwiML; an empty response sends nothing back by itself. */
	private static final String EMPTY_TWIML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Response/>";

	private final TwilioWebhooks twilio;

	private final MessagingChannels channels;

	private final MessengerConversations conversations;

	MessengerWebhookController(TwilioWebhooks twilio, MessagingChannels channels,
			MessengerConversations conversations) {
		this.twilio = twilio;
		this.channels = channels;
		this.conversations = conversations;
	}

	/** Signed by Twilio, 403 otherwise. For the hospital whose WhatsApp number received it. */
	@PostMapping(path = TWILIO_PATH, consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
			produces = MediaType.APPLICATION_XML_VALUE)
	ResponseEntity<String> twilioWhatsApp(@RequestParam Map<String, String> form,
			@RequestHeader(name = "X-Twilio-Signature", required = false) String signature) {
		if (!this.twilio.isSigned(TWILIO_PATH, form, signature)) {
			log.warn("A WhatsApp message without a valid Twilio signature was refused");
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
		String to = number(form.get("To"));
		String from = number(form.get("From"));
		String messageId = form.get("MessageSid");
		if (to == null || from == null || messageId == null || messageId.length() > 100) {
			return twiml(); // not a message, nothing to retry
		}
		Optional<UUID> hospitalId = this.channels.hospitalOfWhatsApp(to);
		if (hospitalId.isEmpty()) {
			log.warn("A WhatsApp message arrived for a number no hospital has switched on");
			return twiml();
		}
		Incoming incoming = new Incoming(SessionMedium.WHATSAPP, from, messageId, InboxMessage.Kind.TEXT,
				form.getOrDefault("Body", ""), null);
		TenantContext.runAs(TenantScope.hospital(hospitalId.get()), () -> this.conversations.receive(incoming));
		return twiml();
	}

	/**
	 * Telegram sends back the secret Niva gave it, 403 otherwise. Only private chats are answered; a contact counts
	 * only if it is the sender's own number.
	 */
	@PostMapping(path = "/api/v1/webhooks/telegram/{channelId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void telegramUpdate(@PathVariable UUID channelId, @RequestBody JsonNode update,
			@RequestHeader(name = "X-Telegram-Bot-Api-Secret-Token", required = false) String secret) {
		UUID hospitalId = this.channels.hospitalOfTelegram(channelId, secret).orElseThrow(() -> {
			log.warn("A Telegram update without the right secret was refused");
			return new ResponseStatusException(HttpStatus.FORBIDDEN);
		});
		JsonNode message = update.path("message");
		long updateId = update.path("update_id").asLong(-1);
		long chatId = message.path("chat").path("id").asLong(0);
		if (updateId < 0 || chatId == 0 || !"private".equals(message.path("chat").path("type").asString(""))) {
			return; // groups and channels are not conversations with a patient
		}
		Incoming incoming = telegram(message, String.valueOf(chatId), String.valueOf(updateId));
		TenantContext.runAs(TenantScope.hospital(hospitalId), () -> this.conversations.receive(incoming));
	}

	private static Incoming telegram(JsonNode message, String chatId, String updateId) {
		Language language = MessengerConversations.languageOf(message.path("from").path("language_code").asString(null));
		JsonNode contact = message.path("contact");
		if (!contact.isMissingNode()) {
			long sender = message.path("from").path("id").asLong(0);
			boolean own = sender != 0 && contact.path("user_id").asLong(-1) == sender;
			return new Incoming(SessionMedium.TELEGRAM, chatId, updateId, InboxMessage.Kind.CONTACT,
					own ? contact.path("phone_number").asString(null) : null, language);
		}
		return new Incoming(SessionMedium.TELEGRAM, chatId, updateId, InboxMessage.Kind.TEXT,
				message.path("text").asString(""), language);
	}

	/** @return E.164 from {@code whatsapp:+91...}, or null */
	private static String number(String address) {
		if (address == null || !address.startsWith(WHATSAPP_PREFIX)) {
			return null;
		}
		String number = address.substring(WHATSAPP_PREFIX.length());
		return number.matches("\\+[1-9]\\d{7,14}") ? number : null;
	}

	private static ResponseEntity<String> twiml() {
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(EMPTY_TWIML);
	}

}
