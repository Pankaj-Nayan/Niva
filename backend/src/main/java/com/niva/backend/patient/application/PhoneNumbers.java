package com.niva.backend.patient.application;

import com.niva.backend.shared.web.InvalidRequestException;

import org.springframework.stereotype.Component;

/** Brings phone numbers into one form, so the same number is never stored twice. */
@Component
public class PhoneNumbers {

	private final String defaultCountryCode;

	PhoneNumbers(PatientProperties properties) {
		this.defaultCountryCode = properties.defaultCountryCode();
	}

	/** {@code 098765 43210}, {@code 9876543210} and {@code +91-98765-43210} are all the same number. */
	public String normalize(String input) {
		String compact = input.replaceAll("[\\s().-]", "");
		if (compact.startsWith("00")) {
			compact = "+" + compact.substring(2);
		}
		else if (!compact.startsWith("+")) {
			compact = this.defaultCountryCode + compact.replaceFirst("^0", "");
		}
		if (!compact.matches("\\+[1-9][0-9]{7,14}")) {
			throw new InvalidRequestException("The phone number is not valid");
		}
		return compact;
	}

}
