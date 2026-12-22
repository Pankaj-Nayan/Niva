package com.niva.backend.shared.i18n;

import java.util.Locale;

/** Languages patients and staff are addressed in: by messages and by the AI receptionist. */
public enum Language {

	ENGLISH("en"), HINDI("hi"), KANNADA("kn");

	private final String code;

	Language(String code) {
		this.code = code;
	}

	/** ISO 639-1. */
	public String code() {
		return this.code;
	}

	public Locale locale() {
		return Locale.of(this.code);
	}

}
