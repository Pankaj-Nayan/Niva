package com.niva.backend.notification;

import java.util.Optional;
import java.util.UUID;

/** Which hospital a message from a messenger is for. Callable without a hospital in scope. */
public interface MessagingChannels {

	/** @param number the hospital's WhatsApp number that received the message, E.164 */
	Optional<UUID> hospitalOfWhatsApp(String number);

	/**
	 * @param channelId from the address Telegram posts to
	 * @param secret the secret Telegram sent back; the hospital only if it matches
	 */
	Optional<UUID> hospitalOfTelegram(UUID channelId, String secret);

	/** Whether the current hospital has set up and switched on the messenger. */
	boolean isOpen(Messenger messenger);

}
