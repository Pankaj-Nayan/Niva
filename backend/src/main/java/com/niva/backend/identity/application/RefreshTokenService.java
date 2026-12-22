package com.niva.backend.identity.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import com.niva.backend.identity.application.IdentityExceptions.InvalidRefreshTokenException;
import com.niva.backend.identity.domain.RefreshToken;
import com.niva.backend.identity.domain.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RefreshTokenService {

	private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

	private static final int TOKEN_BYTES = 32;

	private final SecureRandom random = new SecureRandom();

	private final RefreshTokenRepository repository;

	private final IdentityProperties properties;

	private final Clock clock;

	RefreshTokenService(RefreshTokenRepository repository, IdentityProperties properties, Clock clock) {
		this.repository = repository;
		this.properties = properties;
		this.clock = clock;
	}

	/** Starts a new session (token family) for the user. */
	@Transactional
	IssuedRefreshToken issueNewFamily(UUID userId) {
		return issue(userId, UUID.randomUUID());
	}

	/**
	 * Exchanges a valid refresh token for the next one in its family. Reuse of an already
	 * rotated token revokes the entire family. Not rolled back on rejection so the family
	 * revocation is committed.
	 */
	@Transactional(noRollbackFor = InvalidRefreshTokenException.class)
	Rotation rotate(String rawToken) {
		RefreshToken current = this.repository.findByTokenHash(hash(rawToken))
			.orElseThrow(InvalidRefreshTokenException::new);
		Instant now = this.clock.instant();
		if (current.isRevoked()) {
			int revoked = this.repository.revokeFamily(current.getFamilyId(), now);
			log.warn("Refresh token reuse detected for user {} (family {}); revoked {} active token(s)",
					current.getUserId(), current.getFamilyId(), revoked);
			throw new InvalidRefreshTokenException();
		}
		if (current.isExpired(now)) {
			throw new InvalidRefreshTokenException();
		}
		current.revoke(now);
		IssuedRefreshToken next = issue(current.getUserId(), current.getFamilyId());
		return new Rotation(current.getUserId(), next);
	}

	/** Revokes the session the given token belongs to. Unknown tokens are ignored. */
	@Transactional
	void revokeFamilyOf(String rawToken) {
		this.repository.findByTokenHash(hash(rawToken))
			.ifPresent(token -> this.repository.revokeFamily(token.getFamilyId(), this.clock.instant()));
	}

	/** Ends every session of the user. */
	@Transactional
	void revokeAllOf(UUID userId) {
		this.repository.revokeAllOfUser(userId, this.clock.instant());
	}

	private IssuedRefreshToken issue(UUID userId, UUID familyId) {
		byte[] bytes = new byte[TOKEN_BYTES];
		this.random.nextBytes(bytes);
		String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		RefreshToken token = RefreshToken.issue(userId, familyId, hash(raw), this.clock.instant(),
				this.properties.refreshTokenTtl());
		this.repository.save(token);
		return new IssuedRefreshToken(raw, token.getExpiresAt());
	}

	static String hash(String rawToken) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	record IssuedRefreshToken(String value, Instant expiresAt) {
	}

	record Rotation(UUID userId, IssuedRefreshToken next) {
	}

}
