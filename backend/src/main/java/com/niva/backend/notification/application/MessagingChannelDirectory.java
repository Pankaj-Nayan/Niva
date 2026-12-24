package com.niva.backend.notification.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.notification.ChatReplies;
import com.niva.backend.notification.Messenger;
import com.niva.backend.notification.MessagingChannels;
import com.niva.backend.notification.WhatsAppSender;
import com.niva.backend.notification.domain.MessagingChannel;
import com.niva.backend.notification.domain.MessagingChannelRepository;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Finds the hospital a messenger message is for, and replies from its number or bot. */
@Component
class MessagingChannelDirectory implements MessagingChannels, ChatReplies {

	private static final Logger log = LoggerFactory.getLogger(MessagingChannelDirectory.class);

	private final MessagingChannelRepository channels;

	private final Optional<WhatsAppSender> whatsApp;

	private final TelegramClient telegram;

	private final TransactionTemplate transactions;

	MessagingChannelDirectory(MessagingChannelRepository channels, Optional<WhatsAppSender> whatsApp,
			TelegramClient telegram, TransactionTemplate transactions) {
		this.channels = channels;
		this.whatsApp = whatsApp;
		this.telegram = telegram;
		this.transactions = transactions;
	}

	@Override
	public Optional<UUID> hospitalOfWhatsApp(String number) {
		List<MessagingChannel> found = TenantContext.callAs(TenantScope.platformWide(), () -> this.transactions
			.execute(status -> this.channels.findByChannelAndAddressAndEnabledTrue(Messenger.WHATSAPP, number)));
		if (found.size() > 1) {
			log.warn("{} hospitals use the same WhatsApp number; its messages are ignored", found.size());
			return Optional.empty();
		}
		return found.stream().findFirst().map(MessagingChannel::getHospitalId);
	}

	@Override
	public Optional<UUID> hospitalOfTelegram(UUID channelId, String secret) {
		if (secret == null) {
			return Optional.empty();
		}
		return TenantContext.callAs(TenantScope.platformWide(),
				() -> this.transactions.execute(status -> this.channels.findById(channelId)))
			.filter(channel -> channel.getChannel() == Messenger.TELEGRAM && channel.isEnabled()
					&& channel.getWebhookSecret() != null
					&& MessageDigest.isEqual(channel.getWebhookSecret().getBytes(StandardCharsets.UTF_8),
							secret.getBytes(StandardCharsets.UTF_8)))
			.map(MessagingChannel::getHospitalId);
	}

	@Override
	public boolean isOpen(Messenger messenger) {
		return this.transactions.execute(status -> this.channels.findByChannel(messenger))
			.filter(MessagingChannel::isEnabled)
			.isPresent();
	}

	@Override
	public void whatsApp(String to, String text) {
		MessagingChannel channel = current(Messenger.WHATSAPP);
		this.whatsApp.orElseThrow(() -> new IllegalStateException("No WhatsApp provider"))
			.sendText(channel.getAddress(), to, text);
	}

	@Override
	public void telegram(String chatId, String text, String contactButton) {
		this.telegram.sendMessage(current(Messenger.TELEGRAM).getSecret(), chatId, text, contactButton);
	}

	private MessagingChannel current(Messenger messenger) {
		return this.transactions.execute(status -> this.channels.findByChannel(messenger))
			.filter(MessagingChannel::isEnabled)
			.orElseThrow(() -> new IllegalStateException("The hospital doesn't use " + messenger));
	}

}
