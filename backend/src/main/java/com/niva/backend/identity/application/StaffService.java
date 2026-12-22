package com.niva.backend.identity.application;

import java.util.List;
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

	StaffService(UserRepository users, RefreshTokenService refreshTokens) {
		this.users = users;
		this.refreshTokens = refreshTokens;
	}

	@Transactional(readOnly = true)
	public List<User> list() {
		return this.users.findByHospitalIdOrderByDisplayName(TenantContext.requireHospitalId());
	}

	/** Blocks login at once and ends all sessions. An access token already issued runs out (15 min). */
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

	private User manageable(UUID userId) {
		User user = this.users.findByIdAndHospitalId(userId, TenantContext.requireHospitalId())
			.orElseThrow(UserNotFoundException::new);
		if (user.getRole() == Role.HOSPITAL_ADMIN) {
			throw new StaffNotManageableException();
		}
		return user;
	}

}
