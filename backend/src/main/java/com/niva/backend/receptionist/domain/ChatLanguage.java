package com.niva.backend.receptionist.domain;

/** Languages the AI receptionist speaks. */
public enum ChatLanguage {

	ENGLISH("en"), HINDI("hi"), KANNADA("kn");

	private final String code;

	ChatLanguage(String code) {
		this.code = code;
	}

	public String code() {
		return this.code;
	}

}
