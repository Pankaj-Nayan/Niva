package com.niva.backend.notification.domain;

import com.niva.backend.shared.crypto.EncryptedText;
import com.niva.backend.shared.crypto.Encryption;

/** Contact data and message contents, which the database only holds encrypted. */
final class EncryptedColumns {

	private EncryptedColumns() {
	}

	static class Recipient extends EncryptedText {

		Recipient(Encryption encryption) {
			super(encryption, "notifications.recipient");
		}

	}

	static class ChannelSecret extends EncryptedText {

		ChannelSecret(Encryption encryption) {
			super(encryption, "messaging_channels.secret");
		}

	}

	static class WebhookSecret extends EncryptedText {

		WebhookSecret(Encryption encryption) {
			super(encryption, "messaging_channels.webhook_secret");
		}

	}

	static class Variables extends EncryptedText {

		Variables(Encryption encryption) {
			super(encryption, "notifications.variables");
		}

	}

}
