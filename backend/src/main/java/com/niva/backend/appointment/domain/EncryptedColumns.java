package com.niva.backend.appointment.domain;

import com.niva.backend.shared.crypto.EncryptedText;
import com.niva.backend.shared.crypto.Encryption;

/** What patients say about a visit is health data, so the database only holds it encrypted. */
final class EncryptedColumns {

	private EncryptedColumns() {
	}

	static class Reason extends EncryptedText {

		Reason(Encryption encryption) {
			super(encryption, "appointments.reason");
		}

	}

	static class CancelReason extends EncryptedText {

		CancelReason(Encryption encryption) {
			super(encryption, "appointments.cancel_reason");
		}

	}

}
