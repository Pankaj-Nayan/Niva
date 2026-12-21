package com.niva.backend.shared.security;

import java.time.Instant;
import java.util.List;

import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtConfigTests {

	private final JwtProperties properties = new JwtProperties("niva-backend", "niva-api", null, null, true);

	private final JwtConfig config = new JwtConfig();

	@Test
	void issuedTokenRoundTripsWithKeyIdAndRoles() throws Exception {
		RSAKey key = JwtConfig.loadOrGenerateKey(this.properties);
		JwtEncoder encoder = this.config.jwtEncoder(key);
		JwtDecoder decoder = this.config.jwtDecoder(key, this.properties);

		String token = encode(encoder, "niva-backend", "niva-api");
		Jwt jwt = decoder.decode(token);

		assertThat(jwt.getSubject()).isEqualTo("user-1");
		assertThat(jwt.getClaimAsStringList(JwtClaims.ROLES)).containsExactly("USER");
		assertThat(jwt.getHeaders()).containsEntry("kid", key.getKeyID());
	}

	@Test
	void rejectsWrongAudienceAndWrongIssuer() throws Exception {
		RSAKey key = JwtConfig.loadOrGenerateKey(this.properties);
		JwtEncoder encoder = this.config.jwtEncoder(key);
		JwtDecoder decoder = this.config.jwtDecoder(key, this.properties);

		assertThatThrownBy(() -> decoder.decode(encode(encoder, "niva-backend", "niva-ai")))
			.isInstanceOf(JwtValidationException.class);
		assertThatThrownBy(() -> decoder.decode(encode(encoder, "someone-else", "niva-api")))
			.isInstanceOf(JwtValidationException.class);
	}

	@Test
	void rejectsTokenSignedByAnotherKey() throws Exception {
		JwtEncoder foreignEncoder = this.config.jwtEncoder(JwtConfig.loadOrGenerateKey(this.properties));
		JwtDecoder decoder = this.config.jwtDecoder(JwtConfig.loadOrGenerateKey(this.properties), this.properties);

		assertThatThrownBy(() -> decoder.decode(encode(foreignEncoder, "niva-backend", "niva-api")))
			.hasMessageContaining("signature");
	}

	@Test
	void failsFastWithoutKeysWhenEphemeralKeyDisabled() {
		JwtProperties production = new JwtProperties("niva-backend", "niva-api", null, null, false);
		assertThatIllegalStateException().isThrownBy(() -> JwtConfig.loadOrGenerateKey(production))
			.withMessageContaining("No JWT signing key configured");
	}

	private static String encode(JwtEncoder encoder, String issuer, String audience) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(issuer)
			.audience(List.of(audience))
			.subject("user-1")
			.issuedAt(now)
			.expiresAt(now.plusSeconds(60))
			.claim(JwtClaims.ROLES, List.of("USER"))
			.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
			.getTokenValue();
	}

}
