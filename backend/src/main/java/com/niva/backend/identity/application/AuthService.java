package com.niva.backend.identity.application;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.identity.application.AccessTokenIssuer.IssuedAccessToken;
import com.niva.backend.identity.application.IdentityExceptions.HospitalSuspendedException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidCredentialsException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidRefreshTokenException;
import com.niva.backend.identity.application.RefreshTokenService.IssuedRefreshToken;
import com.niva.backend.identity.application.RefreshTokenService.Rotation;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Login, token refresh and logout. */
@Service
public class AuthService {

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final AccessTokenIssuer accessTokens;

	private final RefreshTokenService refreshTokens;

	private final LoginAttemptGuard loginAttempts;

	private final HospitalDirectory hospitals;

	/** Compared against when the email is unknown, so response timing doesn't reveal it. */
	private final String dummyPasswordHash;

	AuthService(UserRepository users, PasswordEncoder passwordEncoder, AccessTokenIssuer accessTokens,
			RefreshTokenService refreshTokens, LoginAttemptGuard loginAttempts, HospitalDirectory hospitals) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.accessTokens = accessTokens;
		this.refreshTokens = refreshTokens;
		this.loginAttempts = loginAttempts;
		this.hospitals = hospitals;
		this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	@Transactional
	public AuthResult login(String email, String password, String clientIp) {
		String normalizedEmail = UserAccountService.normalizeEmail(email);
		this.loginAttempts.checkAllowed(normalizedEmail, clientIp);
		User user = this.users.findByEmail(normalizedEmail).orElse(null);
		boolean passwordMatches = this.passwordEncoder.matches(password,
				(user != null) ? user.getPasswordHash() : this.dummyPasswordHash);
		if (user == null || !passwordMatches || !user.isActive()) {
			this.loginAttempts.recordFailure(normalizedEmail, clientIp);
			throw new InvalidCredentialsException();
		}
		this.loginAttempts.recordSuccess(normalizedEmail);
		if (!hospitalAllowsAccess(user)) {
			throw new HospitalSuspendedException(); // only revealed to someone who knows the password
		}
		return issueTokens(user, this.refreshTokens.issueNewFamily(user.getId()));
	}

	/** Not transactional: rotation commits on its own so reuse-detection revocations persist. */
	public AuthResult refresh(String rawRefreshToken) {
		Rotation rotation = this.refreshTokens.rotate(rawRefreshToken);
		User user = this.users.findById(rotation.userId()).filter(User::isActive)
			.filter(this::hospitalAllowsAccess)
			.orElse(null);
		if (user == null) {
			this.refreshTokens.revokeFamilyOf(rotation.next().value());
			throw new InvalidRefreshTokenException();
		}
		return issueTokens(user, rotation.next());
	}

	public void logout(String rawRefreshToken) {
		this.refreshTokens.revokeFamilyOf(rawRefreshToken);
	}

	private boolean hospitalAllowsAccess(User user) {
		return user.getHospitalId() == null || this.hospitals.isActive(user.getHospitalId());
	}

	private AuthResult issueTokens(User user, IssuedRefreshToken refreshToken) {
		IssuedAccessToken accessToken = this.accessTokens.issue(user);
		return new AuthResult(user, accessToken.value(), accessToken.expiresAt(), refreshToken.value(),
				refreshToken.expiresAt());
	}

	public record AuthResult(User user, String accessToken, Instant accessTokenExpiresAt, String refreshToken,
			Instant refreshTokenExpiresAt) {
	}

}
