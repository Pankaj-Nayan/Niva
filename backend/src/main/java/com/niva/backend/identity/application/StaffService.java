package com.niva.backend.identity.application;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.niva.backend.identity.application.IdentityExceptions.StaffNotManageableException;
import com.niva.backend.identity.application.IdentityExceptions.UserNotFoundException;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Staff accounts of the current hospital, managed by its administrators. */
@Service
public class StaffService {

	private static final Logger log = LoggerFactory.getLogger(StaffService.class);

	private final UserRepository users;

	private final RefreshTokenService refreshTokens;

	private final MfaService mfa;

	StaffService(UserRepository users, RefreshTokenService refreshTokens, MfaService mfa) {
		this.users = users;
		this.refreshTokens = refreshTokens;
		this.mfa = mfa;
	}

	@Transactional(readOnly = true)
	public List<User> list() {
		return this.users.findByHospitalIdOrderByDisplayName(TenantContext.requireHospitalId());
	}

	/** Blocks login, ends all sessions and invalidates issued access tokens, all at once. */
	@Transactional
	public User deactivate(UUID userId) {
		User user = manageable(userId);
		user.disable();
		this.refreshTokens.revokeAllOf(userId); // flushes, then clears the persistence context
		log.info("Staff account {} deactivated", userId);
		return manageable(userId);
	}

	@Transactional
	public User reactivate(UUID userId) {
		User user = manageable(userId);
		user.enable();
		log.info("Staff account {} reactivated", userId);
		return user;
	}

	@Transactional(readOnly = true)
	public Set<UUID> withMfa() {
		return this.mfa.enabledAmong(TenantContext.requireHospitalId());
	}

	/** For somebody who lost both the device and the recovery codes. They set it up again at the next login. */
	@Transactional
	public void resetMfa(UUID userId, UUID actor) {
		resetMfa(this.users.findByIdAndHospitalId(userId, TenantContext.requireHospitalId())
			.orElseThrow(UserNotFoundException::new), actor);
	}

	/** For the only administrator of a hospital, or another platform administrator. */
	@Transactional
	public void resetMfaByPlatform(String email, UUID actor) {
		resetMfa(this.users.findByEmail(UserAccountService.normalizeEmail(email))
			.filter(user -> user.getRole() == Role.HOSPITAL_ADMIN || user.getRole() == Role.PLATFORM_ADMIN)
			.orElseThrow(UserNotFoundException::new), actor);
	}

	private void resetMfa(User user, UUID actor) {
		if (user.getId().equals(actor)) {
			throw new StaffNotManageableException(); // a stolen session must not be able to replace the device
		}
		this.mfa.remove(user.getId());
		user.invalidateTokens();
		this.refreshTokens.revokeAllOf(user.getId());
		log.warn("MFA of user {} was reset by {}", user.getId(), actor);
	}

	private User manageable(UUID userId) {
		User user = this.users.findByIdAndHospitalId(userId, TenantContext.requireHospitalId())
			.orElseThrow(UserNotFoundException::new);
		if (user.getRole() == Role.HOSPITAL_ADMIN) {
			throw new StaffNotManageableException();
		}
		return user;
	}

}
