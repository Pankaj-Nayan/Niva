package com.niva.backend.notification.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.niva.backend.notification.TwilioWebhooks;

import org.springframework.stereotype.Component;

/**
 * Checks {@code X-Twilio-Signature} as Twilio computes it: the full public address, then each form parameter's name and
 * value, sorted by name, signed with HMAC-SHA1 and the Auth Token, Base64-encoded.
 * @see <a href="https://www.twilio.com/docs/usage/webhooks/webhooks-security">Webhook security</a>
 */
@Component
class TwilioSignatures implements TwilioWebhooks {

	private final MessagingProperties properties;

	TwilioSignatures(MessagingProperties properties) {
		this.properties = properties;
	}

	@Override
	public boolean isSigned(String path, Map<String, String> form, String signature) {
		if (signature == null || this.properties.twilioAuthToken().isBlank() || !this.properties.receivesWebhooks()) {
			return false;
		}
		StringBuilder signed = new StringBuilder(this.properties.webhookUrl(path));
		new TreeMap<>(form).forEach((name, value) -> signed.append(name).append(value));
		byte[] expected = sign(signed.toString(), this.properties.twilioAuthToken());
		return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII));
	}

	static byte[] sign(String data, String token) {
		try {
			Mac mac = Mac.getInstance("HmacSHA1");
			mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
			return Base64.getEncoder()
				.encode(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
