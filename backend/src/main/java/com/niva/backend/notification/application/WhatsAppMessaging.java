package com.niva.backend.notification.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.WhatsAppOptIns;
import com.niva.backend.notification.WhatsAppSender;
import com.niva.backend.notification.WhatsAppSender.SenderCheck;
import com.niva.backend.notification.domain.MessagingChannel;
import com.niva.backend.notification.domain.MessagingChannelRepository;
import com.niva.backend.notification.domain.WhatsAppOptIn;
import com.niva.backend.notification.domain.WhatsAppOptInRepository;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** The current hospital's WhatsApp number, and the numbers that agreed to get its messages there. */
@Service
public class WhatsAppMessaging implements WhatsAppOptIns {

	private static final Pattern E164 = Pattern.compile("\\+[1-9]\\d{7,14}");

	private final MessagingChannelRepository channels;

	private final WhatsAppOptInRepository optIns;

	private final Optional<WhatsAppSender> sender;

	private final Clock clock;

	private final TransactionTemplate transactions;

	WhatsAppMessaging(MessagingChannelRepository channels, WhatsAppOptInRepository optIns,
			Optional<WhatsAppSender> sender, Clock clock, TransactionTemplate transactions) {
		this.transactions = transactions;
		this.channels = channels;
		this.optIns = optIns;
		this.sender = sender;
		this.clock = clock;
	}

	/** How the platform sends: not at all, only into the log (development), or through the provider. */
	public Provider provider() {
		return this.sender.map(found -> found.isLive() ? Provider.LIVE : Provider.NOT_LIVE).orElse(Provider.NONE);
	}

	@Transactional(readOnly = true)
	public Optional<MessagingChannel> settings() {
		return this.channels.findByChannel(NotificationChannel.WHATSAPP);
	}

	/** @param number the hospital's WhatsApp number, E.164 */
	@Transactional
	public MessagingChannel configure(String number, boolean enabled, UUID by) {
		String address = number.replaceAll("[\\s-]", "");
		if (!E164.matcher(address).matches()) {
			throw new InvalidRequestException("Give the WhatsApp number with its country code, such as +919876543210");
		}
		MessagingChannel channel = settings()
			.orElseGet(() -> MessagingChannel.create(NotificationChannel.WHATSAPP));
		channel.configure(address, enabled, by, this.clock.instant());
		return this.channels.save(channel);
	}

	/**
	 * Asks the provider now whether the number can send, and keeps the answer. Not transactional: the provider can
	 * take seconds to answer, and must not hold a connection meanwhile.
	 */
	public MessagingChannel check() {
		String number = this.transactions.execute(status -> settings()
			.orElseThrow(() -> new ConflictException("Enter the hospital's WhatsApp number first"))
			.getAddress());
		SenderCheck result = this.sender.map(found -> found.check(number)).orElse(SenderCheck.NOT_LIVE);
		return this.transactions.execute(status -> {
			MessagingChannel channel = settings().orElseThrow();
			if (channel.getAddress().equals(number)) { // not changed meanwhile
				channel.checked(result, this.clock.instant());
			}
			return channel;
		});
	}

	/** The hospital's number to send from, if this number gets messages on WhatsApp. */
	@Transactional(readOnly = true)
	public Optional<String> senderFor(String phone) {
		return activeChannel().filter(channel -> isOptedIn(phone)).map(MessagingChannel::getAddress);
	}

	/** The hospital's number, if it sends on WhatsApp now. */
	@Transactional(readOnly = true)
	public Optional<String> activeSender() {
		return activeChannel().map(MessagingChannel::getAddress);
	}

	@Override
	@Transactional(readOnly = true)
	public boolean isOffered() {
		return activeChannel().isPresent();
	}

	@Override
	@Transactional(readOnly = true)
	public boolean isOptedIn(String phone) {
		return this.optIns.findByPhoneHash(hash(phone)).filter(WhatsAppOptIn::isActive).isPresent();
	}

	@Override
	@Transactional
	public void optIn(String phone) {
		if (!isOffered()) {
			throw new ConflictException("The hospital doesn't send messages on WhatsApp");
		}
		String hash = hash(phone);
		this.optIns.findByPhoneHash(hash)
			.ifPresentOrElse(found -> found.optIn(this.clock.instant()),
					() -> this.optIns.save(WhatsAppOptIn.of(hash, this.clock.instant())));
	}

	@Override
	@Transactional
	public void optOut(String phone) {
		this.optIns.findByPhoneHash(hash(phone)).ifPresent(found -> found.optOut(this.clock.instant()));
	}

	private Optional<MessagingChannel> activeChannel() {
		if (this.sender.isEmpty()) {
			return Optional.empty();
		}
		return this.channels.findByChannel(NotificationChannel.WHATSAPP).filter(MessagingChannel::isEnabled);
	}

	static String hash(String phone) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(phone.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	public enum Provider {

		/** No WhatsApp provider is set up for the platform. */
		NONE,

		/** Development: messages are only written to the log. */
		NOT_LIVE,

		LIVE

	}

}
