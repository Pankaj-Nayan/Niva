package com.niva.backend.shared.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * JWT signing/verification settings.
 *
 * @param issuer value of the {@code iss} claim
 * @param audience value required in the {@code aud} claim of incoming tokens
 * @param privateKeyLocation PKCS#8 PEM private key (e.g. {@code file:/run/secrets/jwt-private.pem})
 * @param publicKeyLocation X.509 PEM public key matching the private key
 * @param generateEphemeralKey when no key locations are set, generate a throwaway key pair at
 *     startup instead of failing. Only for dev/test: tokens become invalid on every restart.
 */
@ConfigurationProperties("niva.security.jwt")
public record JwtProperties(
		@DefaultValue("niva-backend") String issuer,
		@DefaultValue("niva-api") String audience,
		String privateKeyLocation,
		String publicKeyLocation,
		boolean generateEphemeralKey) {
}
