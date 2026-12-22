package com.niva.backend.identity.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.identity.application.AccessTokenIssuer.IssuedAccessToken;
import com.niva.backend.identity.application.IdentityExceptions.HospitalSuspendedException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidCredentialsException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidRefreshTokenException;
import com.niva.backend.identity.application.IdentityExceptions.MfaExpiredException;
import com.niva.backend.identity.application.IdentityExceptions.WrongCurrentPasswordException;
import com.niva.backend.identity.application.MfaService.Challenge;
import com.niva.backend.identity.application.MfaService.Step;
import com.niva.backend.identity.application.RefreshTokenService.IssuedRefreshToken;
import com.niva.backend.identity.application.RefreshTokenService.Rotation;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.web.InvalidRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Login, token refresh and logout. */
@Service
public class AuthService {

	private static final Logger log = LoggerFactory.getLogger(AuthService.class);

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final UserAccountService accounts;

	private final AccessTokenIssuer accessTokens;

	private final RefreshTokenService refreshTokens;

	private final LoginAttemptGuard loginAttempts;

	private final HospitalDirectory hospitals;

	private final MfaService mfa;

	/** Compared against when the email is unknown, so response timing doesn't reveal it. */
	private final String dummyPasswordHash;

	AuthService(UserRepository users, PasswordEncoder passwordEncoder, UserAccountService accounts,
			AccessTokenIssuer accessTokens, RefreshTokenService refreshTokens, LoginAttemptGuard loginAttempts, HospitalDirectory hospitals,
			MfaService mfa) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.accounts = accounts;
		this.accessTokens = accessTokens;
		this.refreshTokens = refreshTokens;
		this.loginAttempts = loginAttempts;
		this.hospitals = hospitals;
		this.mfa = mfa;
		this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	@Transactional
	public LoginResult login(String email, String password, String clientIp) {
		String normalizedEmail = UserAccountService.normalizeEmail(email);
		this.loginAttempts.begin(normalizedEmail, clientIp);
		User user = this.users.findByEmail(normalizedEmail).orElse(null);
		boolean passwordMatches = this.passwordEncoder.matches(password,
				(user != null) ? user.getPasswordHash() : this.dummyPasswordHash);
		if (user == null || !passwordMatches || !user.isActive()) {
			throw new InvalidCredentialsException();
		}
		if (!hospitalAllowsAccess(user)) {
			throw new HospitalSuspendedException(); // only revealed to someone who knows the password
		}
		// Until the second step is done, this counts as a failed attempt: otherwise somebody who knows the
		// password could reset the limit and go on guessing codes.
		return this.mfa.nextStep(user)
			.map(step -> LoginResult.incomplete(this.mfa.challenge(user, step)))
			.orElseGet(() -> LoginResult.complete(completeLogin(user, clientIp)));
	}

	/** Second step: a code of the authenticator app, or a recovery code. */
	@Transactional
	public LoginResult verifyMfa(String challenge, String code, String clientIp) {
		User user = pending(challenge, Step.VERIFY);
		this.loginAttempts.beginSecondStep(user.getEmail());
		boolean complete = this.mfa.verify(user, code);
		this.mfa.close(challenge);
		if (!complete) {
			this.loginAttempts.unlock(user.getEmail());
			return LoginResult.incomplete(this.mfa.challenge(user, Step.SETUP));
		}
		return LoginResult.complete(completeLogin(user, clientIp));
	}

	@Transactional
	public MfaService.Setup beginMfaSetup(String challenge) {
		return this.mfa.beginSetup(pending(challenge, Step.SETUP));
	}

	@Transactional
	public MfaSetupResult confirmMfaSetup(String challenge, String code, String clientIp) {
		User user = pending(challenge, Step.SETUP);
		this.loginAttempts.beginSecondStep(user.getEmail());
		List<String> recoveryCodes = this.mfa.confirmSetup(user, code);
		this.mfa.close(challenge);
		return new MfaSetupResult(completeLogin(user, clientIp), recoveryCodes);
	}

	/** Checked again, because the account may have changed since the password was entered. */
	private User pending(String challenge, Step step) {
		MfaService.Pending pending = this.mfa.pending(challenge, step);
		return this.users.findById(pending.userId())
			.filter(User::isActive)
			.filter(user -> user.getTokenVersion() == pending.tokenVersion())
			.filter(this::hospitalAllowsAccess)
			.orElseThrow(MfaExpiredException::new);
	}

	private AuthResult completeLogin(User user, String clientIp) {
		this.loginAttempts.succeeded(user.getEmail(), clientIp);
		return issueTokens(user, this.refreshTokens.issueNewFamily(user.getId()));
	}

	/**
	 * Changes the password of a logged-in user, ends all their sessions and starts a new one for the
	 * caller. Wrong current passwords count as failed logins, so a stolen session can't be used to guess.
	 */
	@Transactional(noRollbackFor = WrongCurrentPasswordException.class)
	public AuthResult changePassword(UUID userId, String currentPassword, String newPassword, String clientIp) {
		User user = this.users.findById(userId).filter(User::isActive).orElseThrow(InvalidCredentialsException::new);
		this.loginAttempts.begin(user.getEmail(), clientIp);
		if (!this.passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
			throw new WrongCurrentPasswordException();
		}
		if (currentPassword.equals(newPassword)) {
			throw new InvalidRequestException("The new password must differ from the current one");
		}
		this.accounts.changePassword(user, newPassword);
		this.refreshTokens.revokeAllOf(userId);
		this.loginAttempts.succeeded(user.getEmail(), clientIp);
		log.info("User {} changed their password", userId);
		return issueTokens(user, this.refreshTokens.issueNewFamily(userId));
	}

	/** Not transactional: rotation commits on its own so reuse-detection revocations persist. */
	public AuthResult refresh(String rawRefreshToken) {
		Rotation rotation = this.refreshTokens.rotate(rawRefreshToken);
		User user = this.users.findById(rotation.userId()).filter(User::isActive)
			.filter(this::hospitalAllowsAccess)
			.filter(found -> !this.mfa.isSetupMissing(found))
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

	/** Either logged in, or a challenge for the next step. */
	public record LoginResult(AuthResult session, Challenge challenge) {

		static LoginResult complete(AuthResult session) {
			return new LoginResult(session, null);
		}

		static LoginResult incomplete(Challenge challenge) {
			return new LoginResult(null, challenge);
		}

	}

	public record MfaSetupResult(AuthResult session, List<String> recoveryCodes) {

		@Override
		public String toString() {
			return "MfaSetupResult[***]";
		}

	}

	public record AuthResult(User user, String accessToken, Instant accessTokenExpiresAt, String refreshToken,
			Instant refreshTokenExpiresAt) {
	}

}
