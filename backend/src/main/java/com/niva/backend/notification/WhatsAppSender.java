package com.niva.backend.notification;

import java.util.Map;

/**
 * Delivers WhatsApp messages through a provider. At most one implementation is active, selected with
 * {@code niva.notification.whatsapp-sender}. Without one, WhatsApp messages go out by SMS instead.
 * Messages that the business starts must use a template the provider approved, so only templates are sent.
 */
public interface WhatsAppSender {

	/**
	 * Hands the message over to the provider. Any exception counts as not sent. Its message must not contain the
	 * number or the values.
	 * @param from the hospital's WhatsApp number, E.164
	 * @param to E.164
	 * @param templateId the provider's id of the approved template
	 * @param values the template's placeholders, numbered from 1
	 * @param reportPath where the provider reports whether the message arrived, or null for no report
	 * @throws NotReachableException if trying again is pointless: the message should go by SMS
	 */
	void send(String from, String to, String templateId, Map<String, String> values, String reportPath);

	/**
	 * A reply in a conversation the patient started: free text is allowed for 24 hours after their last message.
	 * Any exception counts as not sent.
	 */
	void sendText(String from, String to, String text);

	/** Asks the provider, now, whether the hospital's number can send. */
	SenderCheck check(String from);

	/** Whether messages really leave, or are only written to the log for development. */
	boolean isLive();

	enum SenderCheck {

		/** The provider lists the number and it can send. */
		READY,

		/** The provider lists the number, but it can't send yet, for example while WhatsApp reviews it. */
		NOT_READY,

		/** The provider's account has no such WhatsApp number. */
		NOT_FOUND,

		/** The provider refused the platform's key. */
		KEY_REJECTED,

		/** The provider could not be reached; try again later. */
		UNREACHABLE,

		/** Development: nothing is sent, messages are only written to the log. */
		NOT_LIVE,

		/** Telegram: the bot works, but Niva has no public address that Telegram could send messages to. */
		NO_WEBHOOK

	}

	/** The number can't get this message on WhatsApp: not on WhatsApp, invalid, or outside what's allowed. */
	class NotReachableException extends RuntimeException {

		public NotReachableException() {
			super("The provider can't deliver to the number on WhatsApp");
		}

	}

}
