package com.niva.backend.identity.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

import com.niva.backend.identity.application.IdentityExceptions.EmailAlreadyRegisteredException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidPasswordException;
import com.niva.backend.identity.application.IdentityExceptions.UserNotFoundException;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.Role;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account provisioning and lookup. There is intentionally no public self-registration. Accounts
 * are created by trusted callers only: the bootstrap initializer and invite acceptance.
 */
@Service
public class UserAccountService {

	static final int MIN_PASSWORD_LENGTH = 8;

	/** BCrypt only uses the first 72 bytes; reject longer passwords instead of truncating. */
	static final int MAX_PASSWORD_BYTES = 72;

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final Clock clock;

	UserAccountService(UserRepository users, PasswordEncoder passwordEncoder, Clock clock) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.clock = clock;
	}

	/**
	 * Creates an active account.
	 * @param hospitalId required for tenant roles, {@code null} for {@link Role#PLATFORM_ADMIN}
	 */
	@Transactional
	public User createAccount(String email, String rawPassword, String displayName, Role role, UUID hospitalId) {
		String normalizedEmail = normalizeEmail(email);
		requireAcceptablePassword(rawPassword);
		if (this.users.existsByEmail(normalizedEmail)) {
			throw new EmailAlreadyRegisteredException();
		}
		User user = User.create(normalizedEmail, this.passwordEncoder.encode(rawPassword), displayName.strip(), role,
				hospitalId, this.clock.instant());
		try {
			return this.users.saveAndFlush(user);
		}
		catch (DataIntegrityViolationException ex) {
			throw new EmailAlreadyRegisteredException(); // concurrent creation with the same email
		}
	}

	void changePassword(User user, String rawPassword) {
		requireAcceptablePassword(rawPassword);
		user.changePassword(this.passwordEncoder.encode(rawPassword));
	}

	@Transactional(readOnly = true)
	public User getById(UUID id) {
		return this.users.findById(id).orElseThrow(UserNotFoundException::new);
	}

	@Transactional(readOnly = true)
	public boolean existsByEmail(String email) {
		return this.users.existsByEmail(normalizeEmail(email));
	}

	@Transactional(readOnly = true)
	public boolean platformAdminExists() {
		return this.users.existsByRole(Role.PLATFORM_ADMIN);
	}

	static String normalizeEmail(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	private static void requireAcceptablePassword(String password) {
		if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
			throw new InvalidPasswordException("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
		}
		if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new InvalidPasswordException("Password must be at most " + MAX_PASSWORD_BYTES + " bytes");
		}
	}

}
