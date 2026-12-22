package com.niva.backend.notification;

/**
 * Delivers e-mails through a provider ({@link SmsSender} does SMS). Exactly one implementation is active, selected with
 * {@code niva.notification.sender}. Add a provider by implementing this interface.
 */
public interface NotificationSender {

	/** Any exception counts as a failed attempt; the dispatcher retries with backoff. */
	void send(OutboundMessage message);

}
