package com.niva.backend.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.security.JwtClaims;
import com.niva.backend.shared.security.JwtProperties;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
class AccessTokenIssuer {

	private final JwtEncoder encoder;

	private final JwtProperties jwtProperties;

	private final IdentityProperties identityProperties;

	private final Clock clock;

	AccessTokenIssuer(JwtEncoder encoder, JwtProperties jwtProperties, IdentityProperties identityProperties,
			Clock clock) {
		this.encoder = encoder;
		this.jwtProperties = jwtProperties;
		this.identityProperties = identityProperties;
		this.clock = clock;
	}

	IssuedAccessToken issue(User user) {
		Instant now = this.clock.instant();
		Instant expiresAt = now.plus(this.identityProperties.accessTokenTtl());
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
			.issuer(this.jwtProperties.issuer())
			.audience(List.of(this.jwtProperties.audience()))
			.subject(user.getId().toString())
			.issuedAt(now)
			.expiresAt(expiresAt)
			.id(UUID.randomUUID().toString())
			.claim(JwtClaims.ROLES, List.of(user.getRole().name()))
			.claim(JwtClaims.VERSION, user.getTokenVersion());
		if (user.getHospitalId() != null) {
			claims.claim(JwtClaims.HOSPITAL_ID, user.getHospitalId().toString());
		}
		JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
		String token = this.encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
		return new IssuedAccessToken(token, expiresAt);
	}

	record IssuedAccessToken(String value, Instant expiresAt) {
	}

}
