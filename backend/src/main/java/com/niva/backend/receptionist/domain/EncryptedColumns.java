package com.niva.backend.receptionist.domain;

import com.niva.backend.shared.crypto.EncryptedText;
import com.niva.backend.shared.crypto.Encryption;

/** What callers say can be health data, so the database only holds it encrypted. */
final class EncryptedColumns {

	private EncryptedColumns() {
	}

	static class HandoffReason extends EncryptedText {

		HandoffReason(Encryption encryption) {
			super(encryption, "receptionist_sessions.handoff_reason");
		}

	}

	static class UrgencySummary extends EncryptedText {

		UrgencySummary(Encryption encryption) {
			super(encryption, "receptionist_sessions.urgency_summary");
		}

	}

	static class OutcomeNote extends EncryptedText {

		OutcomeNote(Encryption encryption) {
			super(encryption, "care_cases.outcome_note");
		}

	}

	static class Content extends EncryptedText {

		Content(Encryption encryption) {
			super(encryption, "receptionist_messages.content");
		}

	}

	static class Question extends EncryptedText {

		Question(Encryption encryption) {
			super(encryption, "receptionist_callbacks.question");
		}

	}

	static class ChatAddress extends EncryptedText {

		ChatAddress(Encryption encryption) {
			super(encryption, "messenger_chats.address");
		}

	}

	static class ChatPhone extends EncryptedText {

		ChatPhone(Encryption encryption) {
			super(encryption, "messenger_chats.verified_phone");
		}

	}

	static class InboxContent extends EncryptedText {

		InboxContent(Encryption encryption) {
			super(encryption, "messenger_inbox.content");
		}

	}

}
