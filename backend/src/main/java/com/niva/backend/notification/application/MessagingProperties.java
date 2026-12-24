package com.niva.backend.notification.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param webhookBaseUrl where Twilio and Telegram reach this backend from the internet, such as
 *     {@code https://api.hospital.example}. Without it, nothing can be received and delivery reports are not asked for
 * @param twilioAuthToken the account's Auth Token: Twilio signs its webhooks with it, an API key can't
 * @param telegramClient {@code http} (Telegram's Bot API) or {@code simulated} (development: nothing leaves the machine)
 * @param simulator lets hospital admins play a patient on WhatsApp or Telegram. Development only
 */
@ConfigurationProperties("niva.messaging")
public record MessagingProperties(@DefaultValue("") String webhookBaseUrl, @DefaultValue("") String twilioAuthToken,
		@DefaultValue("http") String telegramClient, boolean simulator) {

	public boolean receivesWebhooks() {
		return !this.webhookBaseUrl.isBlank();
	}

	/** The address a provider calls, for a path such as {@code /api/v1/webhooks/twilio/whatsapp}. */
	public String webhookUrl(String path) {
		return this.webhookBaseUrl.replaceAll("/+$", "") + path;
	}

	@Override
	public String toString() {
		return "MessagingProperties[" + this.webhookBaseUrl + ", simulator=" + this.simulator + "]";
	}

}
