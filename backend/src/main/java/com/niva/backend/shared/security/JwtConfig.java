package com.niva.backend.shared.security;

import java.io.IOException;
import java.io.InputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.List;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

/**
 * RS256 key material plus the JWT encoder (used by the identity module to issue tokens)
 * and decoder (used by the resource server to verify every request).
 */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

	private static final Logger log = LoggerFactory.getLogger(JwtConfig.class);

	@Bean
	public RSAKey jwtSigningKey(JwtProperties properties, ResourceLoader resourceLoader) {
		return loadOrGenerateKey(properties, resourceLoader);
	}

	@Bean
	public JwtEncoder jwtEncoder(RSAKey jwtSigningKey) {
		return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwtSigningKey)));
	}

	@Bean
	public JwtDecoder jwtDecoder(RSAKey jwtSigningKey, JwtProperties properties) throws JOSEException {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(jwtSigningKey.toRSAPublicKey())
			.signatureAlgorithm(SignatureAlgorithm.RS256)
			.build();
		decoder.setJwtValidator(validator(properties));
		return decoder;
	}

	/** Not a bean: it accepts only tokens for the AI tool API and must never be used elsewhere. */
	static JwtDecoder aiToolsDecoder(RSAKey jwtSigningKey, JwtProperties properties) throws JOSEException {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(jwtSigningKey.toRSAPublicKey())
			.signatureAlgorithm(SignatureAlgorithm.RS256)
			.build();
		decoder.setJwtValidator(validator(properties.issuer(), ServiceTokens.AUDIENCE_TOOLS));
		return decoder;
	}

	static OAuth2TokenValidator<Jwt> validator(JwtProperties properties) {
		return validator(properties.issuer(), properties.audience());
	}

	private static OAuth2TokenValidator<Jwt> validator(String issuer, String requiredAudience) {
		OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
				aud -> aud != null && aud.contains(requiredAudience));
		return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),
				audience);
	}

	static RSAKey loadOrGenerateKey(JwtProperties properties, ResourceLoader resourceLoader) {
		boolean hasPrivate = StringUtils.hasText(properties.privateKeyLocation());
		boolean hasPublic = StringUtils.hasText(properties.publicKeyLocation());
		if (hasPrivate != hasPublic) {
			throw new IllegalStateException(
					"Both niva.security.jwt.private-key-location and public-key-location must be set together");
		}
		KeyPair keyPair;
		if (hasPrivate) {
			RSAPublicKey publicKey = read(resourceLoader, properties.publicKeyLocation(), RsaKeyConverters.x509());
			RSAPrivateKey privateKey = read(resourceLoader, properties.privateKeyLocation(),
					RsaKeyConverters.pkcs8());
			keyPair = new KeyPair(publicKey, privateKey);
		}
		else if (properties.generateEphemeralKey()) {
			log.warn("No JWT key configured - generating an ephemeral RSA key pair. "
					+ "Issued tokens will be invalid after restart. Never use this in production.");
			keyPair = generateKeyPair();
		}
		else {
			throw new IllegalStateException("No JWT signing key configured. Set niva.security.jwt.private-key-location "
					+ "and public-key-location (env NIVA_JWT_PRIVATE_KEY_LOCATION / NIVA_JWT_PUBLIC_KEY_LOCATION), "
					+ "or enable niva.security.jwt.generate-ephemeral-key for local development.");
		}
		try {
			return new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
				.privateKey((RSAPrivateKey) keyPair.getPrivate())
				.keyUse(KeyUse.SIGNATURE)
				.algorithm(JWSAlgorithm.RS256)
				.keyIDFromThumbprint()
				.build();
		}
		catch (JOSEException ex) {
			throw new IllegalStateException("Could not compute JWK thumbprint", ex);
		}
	}

	static RSAKey loadOrGenerateKey(JwtProperties properties) {
		return loadOrGenerateKey(properties, new DefaultResourceLoader());
	}

	private static <T> T read(ResourceLoader loader, String location, Converter<InputStream, T> converter) {
		try (InputStream in = loader.getResource(location).getInputStream()) {
			T key = converter.convert(in);
			if (key == null) {
				throw new IllegalStateException("Could not parse JWT key at " + location);
			}
			return key;
		}
		catch (IOException ex) {
			throw new IllegalStateException("Could not read JWT key at " + location, ex);
		}
	}

	private static KeyPair generateKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
