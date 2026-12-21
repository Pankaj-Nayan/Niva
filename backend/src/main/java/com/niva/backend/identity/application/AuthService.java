package com.niva.backend.identity.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import com.niva.backend.identity.application.AccessTokenIssuer.IssuedAccessToken;
import com.niva.backend.identity.application.IdentityExceptions.EmailAlreadyRegisteredException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidCredentialsException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidPasswordException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidRefreshTokenException;
import com.niva.backend.identity.application.RefreshTokenService.IssuedRefreshToken;
import com.niva.backend.identity.application.RefreshTokenService.Rotation;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	/** BCrypt only uses the first 72 bytes; reject longer passwords instead of truncating. */
	private static final int MAX_PASSWORD_BYTES = 72;

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final AccessTokenIssuer accessTokens;

	private final RefreshTokenService refreshTokens;

	private final LoginAttemptGuard loginAttempts;

	private final Clock clock;

	/** Compared against when the email is unknown, so response timing doesn't reveal it. */
	private final String dummyPasswordHash;

	AuthService(UserRepository users, PasswordEncoder passwordEncoder, AccessTokenIssuer accessTokens,
			RefreshTokenService refreshTokens, LoginAttemptGuard loginAttempts, Clock clock) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.accessTokens = accessTokens;
		this.refreshTokens = refreshTokens;
		this.loginAttempts = loginAttempts;
		this.clock = clock;
		this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	@Transactional
	public AuthResult register(String email, String password, String displayName) {
		String normalizedEmail = normalize(email);
		requireAcceptablePassword(password);
		if (this.users.existsByEmail(normalizedEmail)) {
			throw new EmailAlreadyRegisteredException();
		}
		Instant now = this.clock.instant();
		User user = User.register(normalizedEmail, this.passwordEncoder.encode(password), displayName.strip(), now);
		try {
			this.users.saveAndFlush(user);
		}
		catch (DataIntegrityViolationException ex) {
			throw new EmailAlreadyRegisteredException(); // concurrent registration with the same email
		}
		return issueTokens(user, this.refreshTokens.issueNewFamily(user.getId()));
	}

	@Transactional
	public AuthResult login(String email, String password, String clientIp) {
		String normalizedEmail = normalize(email);
		this.loginAttempts.checkAllowed(normalizedEmail, clientIp);
		User user = this.users.findByEmail(normalizedEmail).orElse(null);
		boolean passwordMatches = this.passwordEncoder.matches(password,
				(user != null) ? user.getPasswordHash() : this.dummyPasswordHash);
		if (user == null || !passwordMatches || !user.isActive()) {
			this.loginAttempts.recordFailure(normalizedEmail, clientIp);
			throw new InvalidCredentialsException();
		}
		this.loginAttempts.recordSuccess(normalizedEmail);
		return issueTokens(user, this.refreshTokens.issueNewFamily(user.getId()));
	}

	/** Not transactional: rotation commits on its own so reuse-detection revocations persist. */
	public AuthResult refresh(String rawRefreshToken) {
		Rotation rotation = this.refreshTokens.rotate(rawRefreshToken);
		User user = this.users.findById(rotation.userId()).filter(User::isActive).orElse(null);
		if (user == null) {
			this.refreshTokens.revokeFamilyOf(rotation.next().value());
			throw new InvalidRefreshTokenException();
		}
		return issueTokens(user, rotation.next());
	}

	public void logout(String rawRefreshToken) {
		this.refreshTokens.revokeFamilyOf(rawRefreshToken);
	}

	private AuthResult issueTokens(User user, IssuedRefreshToken refreshToken) {
		IssuedAccessToken accessToken = this.accessTokens.issue(user);
		return new AuthResult(user, accessToken.value(), accessToken.expiresAt(), refreshToken.value(),
				refreshToken.expiresAt());
	}

	private static String normalize(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	private static void requireAcceptablePassword(String password) {
		if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new InvalidPasswordException("Password must be at most " + MAX_PASSWORD_BYTES + " bytes");
		}
	}

	public record AuthResult(User user, String accessToken, Instant accessTokenExpiresAt, String refreshToken,
			Instant refreshTokenExpiresAt) {
	}

}
