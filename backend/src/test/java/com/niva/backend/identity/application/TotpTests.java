package com.niva.backend.identity.application;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TotpTests {

	private static final byte[] SECRET = "12345678901234567890".getBytes();

	/** The SHA-1 test vectors of RFC 6238, shortened to six digits. */
	@ParameterizedTest
	@CsvSource({ "59, 287082", "1111111109, 081804", "1111111111, 050471", "1234567890, 005924", "2000000000, 279037",
			"20000000000, 353130" })
	void matchesTheStandard(long time, String code) {
		assertThat(Totp.codeAt(SECRET, Instant.ofEpochSecond(time))).isEqualTo(code);
	}

	@Test
	void acceptsOneStepOfClockDifference() {
		Instant now = Instant.ofEpochSecond(1_234_567_890);
		String code = Totp.codeAt(SECRET, now);
		assertThat(Totp.matchingStep(SECRET, code, now.plusSeconds(30))).hasValue(1_234_567_890 / 30);
		assertThat(Totp.matchingStep(SECRET, code, now.minusSeconds(30))).isPresent();
		assertThat(Totp.matchingStep(SECRET, code, now.plusSeconds(90))).isEmpty();
	}

	@Test
	void base32MatchesTheStandardAndIsReversible() {
		assertThat(Totp.base32("foobar".getBytes())).isEqualTo("MZXW6YTBOI");
		assertThat(Totp.fromBase32(Totp.base32(SECRET))).isEqualTo(SECRET);
	}

}
