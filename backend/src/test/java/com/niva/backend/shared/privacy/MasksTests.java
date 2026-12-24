package com.niva.backend.shared.privacy;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MasksTests {

	@Test
	void showsTheLastFourDigitsOnly() {
		assertThat(Masks.phone("+919876543210")).isEqualTo("+••••••••3210");
		assertThat(Masks.phone("+91 98765 43210")).endsWith("3210").doesNotContain("98765").isEqualTo("+•• ••••• •3210");
	}

	@Test
	void shortOrMissingNumbersShowNothing() {
		assertThat(Masks.phone(null)).isNull();
		assertThat(Masks.phone("1234")).isEqualTo("••••");
		assertThat(Masks.phone("12")).isEqualTo("••••");
	}

}
