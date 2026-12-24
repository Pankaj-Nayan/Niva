package com.niva.backend.notification;

import java.util.Map;

/** Tells requests from Twilio apart from forged ones. */
public interface TwilioWebhooks {

	/**
	 * Whether Twilio signed this request: HMAC-SHA1 of the public address and the sorted form parameters, with the
	 * account's Auth Token. False when no token or public address is set.
	 * @param path such as {@code /api/v1/webhooks/twilio/whatsapp}
	 */
	boolean isSigned(String path, Map<String, String> form, String signature);

}
