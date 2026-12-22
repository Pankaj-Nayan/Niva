package com.niva.backend.notification;

/**
 * Delivers text messages through a provider. At most one implementation is active, selected with
 * {@code niva.notification.sms-sender}. Without one, SMS notifications are skipped and patients
 * can't verify their number. Add a provider by implementing this interface.
 */
public interface SmsSender {

	/**
	 * Any exception counts as not delivered. Its message must not contain the number or the text.
	 * @param phone E.164
	 */
	void send(String phone, String text);

}
