package com.niva.backend.shared.crypto;

import jakarta.persistence.AttributeConverter;

/**
 * Keeps a text column encrypted. Each column has its own subclass, so that a value can't be moved to
 * another column unnoticed. The database can't search or sort such columns.
 */
public abstract class EncryptedText implements AttributeConverter<String, String> {

	private final Encryption encryption;

	private final String column;

	/** @param column as {@code table.column}. Never change it: existing values depend on it */
	protected EncryptedText(Encryption encryption, String column) {
		this.encryption = encryption;
		this.column = column;
	}

	@Override
	public String convertToDatabaseColumn(String value) {
		return (value != null) ? this.encryption.encrypt(value, this.column) : null;
	}

	@Override
	public String convertToEntityAttribute(String stored) {
		return (stored != null) ? this.encryption.decrypt(stored, this.column) : null;
	}

}
