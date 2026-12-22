package com.niva.backend.shared.security;

import org.junit.jupiter.api.Test;

import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/** Integration tests use a cheaper encoder, so the one for production is checked here. */
class PasswordEncoderTests {

	@Test
	void productionUsesBcryptWithFullCost() {
		PasswordEncoder encoder = new SecurityConfig().passwordEncoder();
		String hash = encoder.encode("correct-horse-battery");
		assertThat(hash).startsWith("{bcrypt}$2a$10$");
		assertThat(encoder.matches("correct-horse-battery", hash)).isTrue();
		assertThat(encoder.matches("wrong", hash)).isFalse();
	}

}
