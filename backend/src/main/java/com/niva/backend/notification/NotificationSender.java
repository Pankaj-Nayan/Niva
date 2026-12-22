package com.niva.backend.notification;

/**
 * Delivers one message through a provider. Exactly one implementation is active, selected with
 * {@code niva.notification.sender}. Add a provider by implementing this interface.
 */
public interface NotificationSender {

	boolean supports(NotificationChannel channel);

	/** Any exception counts as a failed attempt; the dispatcher retries with backoff. */
	void send(OutboundMessage message);

}
