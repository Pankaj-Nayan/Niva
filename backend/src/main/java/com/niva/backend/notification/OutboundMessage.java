package com.niva.backend.notification;

import java.util.UUID;

/** A rendered message, ready to send. {@code toString} hides personal data and secret links. */
public record OutboundMessage(UUID notificationId, NotificationChannel channel, String recipient, String subject,
		String body) {

	@Override
	public String toString() {
		return "OutboundMessage[" + this.notificationId + ", " + this.channel + "]";
	}

}
