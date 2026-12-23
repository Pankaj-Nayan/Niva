package com.niva.backend.patient.application;

import com.niva.backend.shared.web.InvalidRequestException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhoneNumbersTests {

	private final PhoneNumbers phoneNumbers = new PhoneNumbers(new PatientProperties("+91", 8));

	@ParameterizedTest
	@ValueSource(strings = { "9876543210", "098765 43210", "+91-98765-43210", "0091 (98765) 43210" })
	void sameNumberHasOneForm(String input) {
		assertThat(this.phoneNumbers.normalize(input)).isEqualTo("+919876543210");
	}

	@ParameterizedTest
	@ValueSource(strings = { "12", "call me", "+0123456789", "+91987654321012345" })
	void invalidNumbersAreRejectedWithoutQuotingThem(String input) {
		assertThatThrownBy(() -> this.phoneNumbers.normalize(input)).isInstanceOf(InvalidRequestException.class)
			.hasMessageNotContaining(input);
	}

}
