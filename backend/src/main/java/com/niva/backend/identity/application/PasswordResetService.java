package com.niva.backend.identity.application;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.identity.PasswordResetRequested;
import com.niva.backend.identity.PasswordResetTokens;
import com.niva.backend.identity.application.IdentityExceptions.InvalidPasswordResetException;
import com.niva.backend.identity.application.IdentityExceptions.TooManyPasswordResetsException;
import com.niva.backend.identity.domain.PasswordReset;
import com.niva.backend.identity.domain.PasswordResetRepository;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Forgotten passwords. The answer to a request never depends on whether the account exists: the
 * lookup happens after the response, so neither its content nor its duration gives that away, and
 * the limits count unknown addresses too.
 */
@Service
public class PasswordResetService implements PasswordResetTokens {

	private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

	private static final int TOKEN_BYTES = 32;

	private final SecureRandom random = new SecureRandom();

	private final PasswordResetRepository resets;

	private final UserRepository users;

	private final UserAccountService accounts;

	private final RefreshTokenService refreshTokens;

	private final LoginAttemptGuard loginAttempts;

	private final HospitalDirectory hospitals;

	private final RateLimiter rateLimiter;

	private final IdentityProperties.PasswordResets settings;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate transactions;

	private final TaskExecutor executor;

	private final Clock clock;

	PasswordResetService(PasswordResetRepository resets, UserRepository users, UserAccountService accounts,
			RefreshTokenService refreshTokens, LoginAttemptGuard loginAttempts, HospitalDirectory hospitals,
			RateLimiter rateLimiter, IdentityProperties properties, ApplicationEventPublisher events,
			TransactionTemplate transactions, @Qualifier("applicationTaskExecutor") TaskExecutor executor,
			Clock clock) {
		this.resets = resets;
		this.users = users;
		this.accounts = accounts;
		this.refreshTokens = refreshTokens;
		this.loginAttempts = loginAttempts;
		this.hospitals = hospitals;
		this.rateLimiter = rateLimiter;
		this.settings = properties.passwordResets();
		this.events = events;
		this.transactions = transactions;
		this.executor = executor;
		this.clock = clock;
	}

	/** Sends a link if the address belongs to an account that can log in. Tells the caller nothing. */
	public void request(String email, String clientIp) {
		String normalizedEmail = UserAccountService.normalizeEmail(email);
		if (!this.rateLimiter.tryAcquire("password-reset:ip:" + clientIp, this.settings.maxRequestsPerIp(),
				this.settings.window())
				|| !this.rateLimiter.tryAcquire("password-reset:email:" + RefreshTokenService.hash(normalizedEmail),
						this.settings.maxRequestsPerEmail(), this.settings.window())) {
			throw new TooManyPasswordResetsException();
		}
		this.executor.execute(() -> {
			try {
				createFor(normalizedEmail);
			}
			catch (RuntimeException ex) {
				log.error("Password reset request could not be processed: {}", ex.getClass().getSimpleName());
			}
		});
	}

	private void createFor(String normalizedEmail) {
		User user = this.users.findByEmail(normalizedEmail)
			.filter(User::isActive)
			.filter(found -> found.getHospitalId() == null || this.hospitals.isActive(found.getHospitalId()))
			.orElse(null);
		if (user == null) {
			return;
		}
		TenantScope scope = (user.getHospitalId() != null) ? TenantScope.hospital(user.getHospitalId())
				: TenantScope.platformWide();
		TenantContext.runAs(scope, () -> this.transactions.executeWithoutResult(status -> {
			PasswordReset reset = this.resets
				.save(PasswordReset.create(user.getId(), this.clock.instant(), this.settings.ttl()));
			this.events.publishEvent(new PasswordResetRequested(reset.getId(), user.getHospitalId(), user.getEmail(),
					user.getDisplayName()));
			log.info("Password reset {} requested for user {}", reset.getId(), user.getId());
		}));
	}

	/** In its own transaction: the caller may be finishing another one. */
	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Optional<String> issue(UUID resetId) {
		return this.resets.findByIdForUpdate(resetId)
			.filter(reset -> reset.isUsable(this.clock.instant()))
			.map(reset -> {
				byte[] bytes = new byte[TOKEN_BYTES];
				this.random.nextBytes(bytes);
				String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
				reset.replaceToken(RefreshTokenService.hash(token));
				return token;
			});
	}

	/** Sets the password, ends all sessions and makes every open link of the account useless. */
	@Transactional
	public void confirm(String rawToken, String newPassword, String clientIp) {
		if (!this.rateLimiter.tryAcquire("password-reset-confirm:" + clientIp, this.settings.maxConfirmsPerIp(),
				this.settings.window())) {
			throw new TooManyPasswordResetsException();
		}
		Instant now = this.clock.instant();
		PasswordReset reset = this.resets.findByTokenHash(RefreshTokenService.hash(rawToken))
			.filter(found -> found.isUsable(now))
			.orElseThrow(InvalidPasswordResetException::new);
		User user = this.users.findById(reset.getUserId())
			.filter(User::isActive)
			.orElseThrow(InvalidPasswordResetException::new);
		this.accounts.changePassword(user, newPassword);
		this.resets.closeAllOfUser(user.getId(), now);
		this.refreshTokens.revokeAllOf(user.getId());
		this.loginAttempts.recordSuccess(user.getEmail()); // a locked-out user can log in at once
		log.info("Password of user {} was reset", user.getId());
	}

}
