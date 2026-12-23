package com.niva.backend.identity;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Staff accounts of the current hospital, for other modules. */
@Service
public class StaffDirectory {

	private final UserRepository users;

	StaffDirectory(UserRepository users) {
		this.users = users;
	}

	@Transactional(readOnly = true)
	public Optional<StaffMember> find(UUID userId) {
		return this.users.findByIdAndHospitalId(userId, TenantContext.requireHospitalId())
			.map(user -> new StaffMember(user.getId(), user.getDisplayName(), user.getRole(), user.isActive()));
	}

	/** Active accounts of the current hospital with one of the roles, by name. */
	@Transactional(readOnly = true)
	public List<StaffMember> withRoles(Collection<Role> roles) {
		return this.users.findByHospitalIdOrderByDisplayName(TenantContext.requireHospitalId())
			.stream()
			.filter(user -> user.isActive() && roles.contains(user.getRole()))
			.map(user -> new StaffMember(user.getId(), user.getDisplayName(), user.getRole(), true))
			.toList();
	}

}
