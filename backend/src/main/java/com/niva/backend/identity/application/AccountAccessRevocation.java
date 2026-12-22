package com.niva.backend.identity.application;

import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.AccessRevocation;
import com.niva.backend.shared.security.JwtClaims;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads the current state from the database: two primary-key lookups, always up to date. */
@Component
class AccountAccessRevocation implements AccessRevocation {

	private final UserRepository users;

	private final HospitalDirectory hospitals;

	AccountAccessRevocation(UserRepository users, HospitalDirectory hospitals) {
		this.users = users;
		this.hospitals = hospitals;
	}

	@Override
	@Transactional(readOnly = true)
	public boolean allows(Jwt userToken) {
		Number version = userToken.getClaim(JwtClaims.VERSION);
		if (version == null || this.users.findActiveTokenVersion(UUID.fromString(userToken.getSubject()))
			.filter(current -> current == version.intValue())
			.isEmpty()) {
			return false;
		}
		String hospitalId = userToken.getClaimAsString(JwtClaims.HOSPITAL_ID);
		return hospitalId == null || this.hospitals.isActive(UUID.fromString(hospitalId));
	}

}
