package com.niva.backend.patient.domain;

import java.time.LocalDate;

import com.niva.backend.shared.crypto.EncryptedText;
import com.niva.backend.shared.crypto.Encryption;
import jakarta.persistence.AttributeConverter;

/** Personal data that nobody searches for, which the database only holds encrypted. */
final class EncryptedColumns {

	private EncryptedColumns() {
	}

	static class Email extends EncryptedText {

		Email(Encryption encryption) {
			super(encryption, "patients.email");
		}

	}

	static class Notes extends EncryptedText {

		Notes(Encryption encryption) {
			super(encryption, "patients.notes");
		}

	}

	static class DateOfBirth implements AttributeConverter<LocalDate, String> {

		private static final String COLUMN = "patients.date_of_birth";

		private final Encryption encryption;

		DateOfBirth(Encryption encryption) {
			this.encryption = encryption;
		}

		@Override
		public String convertToDatabaseColumn(LocalDate value) {
			return (value != null) ? this.encryption.encrypt(value.toString(), COLUMN) : null;
		}

		@Override
		public LocalDate convertToEntityAttribute(String stored) {
			return (stored != null) ? LocalDate.parse(this.encryption.decrypt(stored, COLUMN)) : null;
		}

	}

	static class GenderText implements AttributeConverter<Gender, String> {

		private static final String COLUMN = "patients.gender";

		private final Encryption encryption;

		GenderText(Encryption encryption) {
			this.encryption = encryption;
		}

		@Override
		public String convertToDatabaseColumn(Gender value) {
			return (value != null) ? this.encryption.encrypt(value.name(), COLUMN) : null;
		}

		@Override
		public Gender convertToEntityAttribute(String stored) {
			return (stored != null) ? Gender.valueOf(this.encryption.decrypt(stored, COLUMN)) : null;
		}

	}

}
