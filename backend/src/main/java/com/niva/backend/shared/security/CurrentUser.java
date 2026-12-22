package com.niva.backend.shared.security;

import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

/** The authenticated user, read from the verified access token. */
public record CurrentUser(UUID id, List<String> roles) {

	public static CurrentUser from(Jwt jwt) {
		List<String> roles = jwt.getClaimAsStringList(JwtClaims.ROLES);
		return new CurrentUser(UUID.fromString(jwt.getSubject()), (roles != null) ? List.copyOf(roles) : List.of());
	}

	public boolean hasRole(Role role) {
		return this.roles.contains(role.name());
	}

}
