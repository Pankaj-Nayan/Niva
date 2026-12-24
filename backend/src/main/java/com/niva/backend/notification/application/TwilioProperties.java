package com.niva.backend.notification.application;

import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/**
 * @param apiKeySid an API key rather than the account's main token: it can be revoked on its own
 * @param from phone number or registered sender name; or instead:
 * @param messagingServiceSid lets Twilio choose from the senders of a messaging service
 */
@ConfigurationProperties("niva.notification.twilio")
record TwilioProperties(@DefaultValue("https://api.twilio.com") String baseUrl, @DefaultValue("") String accountSid,
		@DefaultValue("") String apiKeySid, @DefaultValue("") String apiKeySecret, @DefaultValue("") String from,
		@DefaultValue("") String messagingServiceSid) {

	private static final Pattern LOCAL = Pattern.compile("http://localhost(:\\d+)?");

	/** Says what is wrong without quoting any value. */
	void validate() {
		validateAccount();
		require(StringUtils.hasText(this.from) != StringUtils.hasText(this.messagingServiceSid),
				"set either NIVA_TWILIO_FROM or NIVA_TWILIO_MESSAGING_SERVICE_SID");
		if (StringUtils.hasText(this.messagingServiceSid)) {
			requireSid("NIVA_TWILIO_MESSAGING_SERVICE_SID", this.messagingServiceSid, "MG");
		}
	}

	/** What WhatsApp needs too: the senders are the hospitals' numbers. */
	void validateAccount() {
		requireSid("NIVA_TWILIO_ACCOUNT_SID", this.accountSid, "AC");
		requireSid("NIVA_TWILIO_API_KEY_SID", this.apiKeySid, "SK");
		require(StringUtils.hasText(this.apiKeySecret), "NIVA_TWILIO_API_KEY_SECRET is not set");
		require(isAllowedAddress(this.baseUrl), "the Twilio address must start with https://");
	}

	static boolean isAllowedAddress(String url) {
		return url.startsWith("https://") || LOCAL.matcher(url).matches();
	}

	private static void requireSid(String name, String value, String prefix) {
		require(value.matches(prefix + "[0-9a-fA-F]{32}"),
				name + " must be " + prefix + " followed by 32 hexadecimal digits");
	}

	private static void require(boolean condition, String problem) {
		if (!condition) {
			throw new IllegalStateException("Twilio: " + problem);
		}
	}

	@Override
	public String toString() {
		return "TwilioProperties[***]";
	}

}
