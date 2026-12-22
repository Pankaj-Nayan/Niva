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

	static class Variables extends EncryptedText {

		Variables(Encryption encryption) {
			super(encryption, "notifications.variables");
		}

	}

}
