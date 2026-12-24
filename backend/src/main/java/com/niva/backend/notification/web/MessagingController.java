package com.niva.backend.notification.web;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.WhatsAppSender.SenderCheck;
import com.niva.backend.notification.application.Outbox;
import com.niva.backend.notification.application.Outbox.Entry;
import com.niva.backend.notification.application.TelegramMessaging;
import com.niva.backend.notification.application.WhatsAppMessaging;
import com.niva.backend.notification.application.WhatsAppMessaging.Provider;
import com.niva.backend.notification.domain.MessagingChannel;
import com.niva.backend.notification.domain.NotificationStatus;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The hospital's WhatsApp number, and the outbox of messages to patients with their outcome. */
@RestController
@RequestMapping("/api/v1/messaging")
@Tag(name = "Messaging")
@Validated
class MessagingController {

	private final WhatsAppMessaging whatsApp;

	private final Outbox outbox;

	private final TelegramMessaging telegram;

	MessagingController(WhatsAppMessaging whatsApp, Outbox outbox, TelegramMessaging telegram) {
		this.whatsApp = whatsApp;
		this.outbox = outbox;
		this.telegram = telegram;
	}

	@Operation(summary = "Show the WhatsApp settings", description = "Whether the platform can send at all "
			+ "(provider), and the hospital's number with the result of its last check.")
	@GetMapping("/whatsapp")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	WhatsAppResponse whatsAppSettings() {
		return WhatsAppResponse.of(this.whatsApp.provider(), this.whatsApp.settings().orElse(null));
	}

	@Operation(summary = "Set the WhatsApp number", description = "The hospital's number registered with WhatsApp "
			+ "through the platform's Twilio account. Messages go there only to patients who opted in, and by SMS "
			+ "when WhatsApp can't deliver.")
	@PutMapping("/whatsapp")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	WhatsAppResponse configureWhatsApp(@Valid @RequestBody WhatsAppNumberRequest request, @AuthenticationPrincipal Jwt jwt) {
		return WhatsAppResponse.of(this.whatsApp.provider(),
				this.whatsApp.configure(request.number(), request.enabled(), UUID.fromString(jwt.getSubject())));
	}

	@Operation(summary = "Check the WhatsApp number now", description = "Asks the provider whether the number can "
			+ "send. NOT_LIVE: no key is set, messages are only written to the log.")
	@PostMapping("/whatsapp/check")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	WhatsAppResponse checkWhatsApp() {
		return WhatsAppResponse.of(this.whatsApp.provider(), this.whatsApp.check());
	}

	@Operation(summary = "Show the Telegram settings", description = "The hospital's bot, never its token, and the "
			+ "result of its last check.")
	@GetMapping("/telegram")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	TelegramResponse telegramSettings() {
		return TelegramResponse.of(this.telegram.isLive(), this.telegram.settings().orElse(null));
	}

	@Operation(summary = "Set the Telegram bot", description = "The token from BotFather. Niva checks it with Telegram "
			+ "at once (400 if Telegram doesn't know it) and has Telegram send the bot's messages here. Patients "
			+ "share their number in the chat before they reach their appointments.")
	@PutMapping("/telegram")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	TelegramResponse configureTelegram(@Valid @RequestBody TelegramBotRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return TelegramResponse.of(this.telegram.isLive(),
				this.telegram.configure(request.token(), request.enabled(), UUID.fromString(jwt.getSubject())));
	}

	@Operation(summary = "Check the Telegram bot now", description = "Asks Telegram whether the token works and "
			+ "registers the webhook again. NO_WEBHOOK: Niva has no public address (NIVA_WEBHOOK_BASE_URL).")
	@PostMapping("/telegram/check")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	TelegramResponse checkTelegram() {
		return TelegramResponse.of(this.telegram.isLive(), this.telegram.check());
	}

	@Operation(summary = "List messages to patients", description = "Newest first, with masked recipients. A "
			+ "WhatsApp message that could not be delivered has an SMS whose fallbackOf names it.")
	@GetMapping("/outbox")
	@PreAuthorize(Access.FRONT_DESK)
	PageResponse<OutboxResponse> outbox(@RequestParam(required = false) NotificationStatus status,
			@RequestParam(required = false) NotificationChannel channel,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return PageResponse.of(this.outbox.list(status, channel, page, size), OutboxResponse::from);
	}

	record WhatsAppNumberRequest(
			@Schema(description = "With country code, such as +919876543210") @NotBlank @Size(max = 30) String number,
			boolean enabled) {
	}

	record WhatsAppResponse(
			@Schema(description = "NONE: the platform has no WhatsApp provider; NOT_LIVE: no key is set, messages "
					+ "are only written to the log") Provider provider,
			@Schema(description = "Null until an admin sets it") String number, boolean enabled,
			@Schema(description = "Null until the number was checked") SenderCheck checkResult,
			@Schema(description = "Null until the number was checked") Instant checkedAt) {

		static WhatsAppResponse of(Provider provider, MessagingChannel channel) {
			if (channel == null) {
				return new WhatsAppResponse(provider, null, false, null, null);
			}
			return new WhatsAppResponse(provider, channel.getAddress(), channel.isEnabled(), channel.getCheckResult(),
					channel.getCheckedAt());
		}

	}

	record TelegramBotRequest(@Schema(description = "From BotFather, such as 123456:ABC-DEF…") @NotBlank @Size(
			max = 200) String token, boolean enabled) {

		@Override
		public String toString() {
			return "TelegramBotRequest[***]";
		}

	}

	record TelegramResponse(@Schema(description = "False: simulated, nothing reaches Telegram") boolean live,
			@Schema(description = "Null until an admin sets the bot") String username, boolean enabled,
			@Schema(description = "Null until the bot was checked") SenderCheck checkResult,
			@Schema(description = "Null until the bot was checked") Instant checkedAt) {

		static TelegramResponse of(boolean live, MessagingChannel channel) {
			if (channel == null) {
				return new TelegramResponse(live, null, false, null, null);
			}
			return new TelegramResponse(live, channel.getAddress(), channel.isEnabled(), channel.getCheckResult(),
					channel.getCheckedAt());
		}

	}

	record OutboxResponse(UUID id, NotificationChannel channel, NotificationTemplate template,
			NotificationStatus status, @Schema(description = "Masked, such as +91 •••••210") String recipient,
			int attempts, @Schema(description = "Why the last attempt failed; null if none did") String lastError,
			Instant createdAt, @Schema(description = "Null until sent") Instant sentAt,
			@Schema(description = "The WhatsApp message this SMS replaces; null for others") UUID fallbackOf,
			@Schema(description = "The appointment the message is about") UUID referenceId) {

		static OutboxResponse from(Entry entry) {
			return new OutboxResponse(entry.id(), entry.channel(), entry.template(), entry.status(), entry.recipient(),
					entry.attempts(), entry.lastError(), entry.createdAt(), entry.sentAt(), entry.fallbackOf(),
					entry.referenceId());
		}

	}

}
