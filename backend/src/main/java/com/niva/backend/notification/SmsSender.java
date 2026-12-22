package com.niva.backend.notification;

import java.time.Duration;

/**
 * Delivers text messages through a provider. At most one implementation is active, selected with
 * {@code niva.notification.sms-sender}. Without one, SMS notifications are skipped and patients
 * can't verify their number. Add a provider by implementing this interface.
 */
public interface SmsSender {

	/**
	 * Hands the text over to the provider. Any exception counts as not sent. Its message must not
	 * contain the number or the text.
	 * @param phone E.164
	 * @param validFor after this time the text is useless and should not be delivered any more
	 * @throws NumberRefusedException if trying again is pointless
	 */
	void send(String phone, String text, Duration validFor);

	/** The number doesn't exist, can't receive text messages, or its owner opted out. */
	class NumberRefusedException extends RuntimeException {

		public NumberRefusedException() {
			super("The provider refused the number");
		}

	}

}
