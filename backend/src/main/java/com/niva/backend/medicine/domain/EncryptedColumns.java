package com.niva.backend.medicine.domain;

import com.niva.backend.shared.crypto.EncryptedText;
import com.niva.backend.shared.crypto.Encryption;

/** What a patient takes is health data, so the database only holds it encrypted. */
final class EncryptedColumns {

	private EncryptedColumns() {
	}

	static class Medicine extends EncryptedText {

		Medicine(Encryption encryption) {
			super(encryption, "medicine_reminders.medicine");
		}

	}

	static class Instructions extends EncryptedText {

		Instructions(Encryption encryption) {
			super(encryption, "medicine_reminders.instructions");
		}

	}

}
