package com.niva.backend.identity.application;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.niva.backend.audit.StaffNames;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.tenancy.TenantContext;

import org.springframework.stereotype.Component;

@Component
class AccountNames implements StaffNames {

	private final UserRepository users;

	AccountNames(UserRepository users) {
		this.users = users;
	}

	@Override
	public Map<UUID, String> namesOf(Collection<UUID> ids) {
		return this.users.findByIdInAndHospitalId(ids, TenantContext.requireHospitalId())
			.stream()
			.collect(Collectors.toMap(User::getId, User::getDisplayName));
	}

}
