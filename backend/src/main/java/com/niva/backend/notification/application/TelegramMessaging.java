package com.niva.backend.notification.application;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.notification.Messenger;
import com.niva.backend.notification.WhatsAppSender.SenderCheck;
import com.niva.backend.notification.application.TelegramClient.RejectedException;
import com.niva.backend.notification.application.TelegramClient.UnreachableException;
import com.niva.backend.notification.domain.MessagingChannel;
import com.niva.backend.notification.domain.MessagingChannelRepository;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The current hospital's Telegram bot. Its admin gives the token from BotFather; Niva checks it with Telegram and
 * tells Telegram where to post messages, with a secret of its own. Calls to Telegram happen outside transactions.
 */
@Service
public class TelegramMessaging {

	private static final SecureRandom RANDOM = new SecureRandom();

	private final MessagingChannelRepository channels;

	private final TelegramClient telegram;

	private final MessagingProperties properties;

	private final TransactionTemplate transactions;

	private final Clock clock;

	TelegramMessaging(MessagingChannelRepository channels, TelegramClient telegram, MessagingProperties properties,
			TransactionTemplate transactions, Clock clock) {
		this.channels = channels;
		this.telegram = telegram;
		this.properties = properties;
		this.transactions = transactions;
		this.clock = clock;
	}

	public boolean isLive() {
		return this.telegram.isLive();
	}

	@Transactional(readOnly = true)
	public Optional<MessagingChannel> settings() {
		return this.channels.findByChannel(Messenger.TELEGRAM);
	}

	/** Checks the token with Telegram, keeps it, and registers the webhook. */
	public MessagingChannel configure(String token, boolean enabled, UUID by) {
		String username = username(token.strip());
		String secret = newSecret();
		MessagingChannel saved = this.transactions.execute(status -> {
			MessagingChannel channel = settings().orElseGet(() -> MessagingChannel.create(Messenger.TELEGRAM));
			channel.configureBot(username, token.strip(), secret, enabled, by, this.clock.instant());
			return this.channels.save(channel);
		});
		return check(saved.getId());
	}

	/** Asks Telegram now whether the bot works, and registers the webhook again. */
	public MessagingChannel check() {
		UUID id = settings().orElseThrow(() -> new ConflictException("Enter the bot's token first")).getId();
		return check(id);
	}

	private MessagingChannel check(UUID id) {
		MessagingChannel channel = this.transactions.execute(status -> this.channels.findById(id).orElseThrow());
		SenderCheck result = register(channel);
		return this.transactions.execute(status -> {
			MessagingChannel current = this.channels.findById(id).orElseThrow();
			current.checked(result, this.clock.instant());
			return current;
		});
	}

	private SenderCheck register(MessagingChannel channel) {
		if (!this.telegram.isLive()) {
			return SenderCheck.NOT_LIVE;
		}
		try {
			this.telegram.username(channel.getSecret());
			if (!this.properties.receivesWebhooks()) {
				return SenderCheck.NO_WEBHOOK;
			}
			this.telegram.setWebhook(channel.getSecret(),
					this.properties.webhookUrl("/api/v1/webhooks/telegram/" + channel.getId()),
					channel.getWebhookSecret());
			return SenderCheck.READY;
		}
		catch (RejectedException ex) {
			return SenderCheck.KEY_REJECTED;
		}
		catch (UnreachableException ex) {
			return SenderCheck.UNREACHABLE;
		}
	}

	private String username(String token) {
		try {
			return this.telegram.username(token);
		}
		catch (RejectedException ex) {
			throw new InvalidRequestException("Telegram doesn't know this token. Copy it again from BotFather.");
		}
		catch (UnreachableException ex) {
			throw new ConflictException("Telegram could not be reached. Try again in a moment.");
		}
	}

	/** Letters, digits, - and _ only, as Telegram allows in secret_token. */
	private static String newSecret() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

}
