package com.niva.backend.shared.security;

/** Custom claim names shared between the token issuer and the token verifier. */
public final class JwtClaims {

	/** User roles without the {@code ROLE_} prefix, e.g. {@code ["USER"]}. */
	public static final String ROLES = "roles";

	private JwtClaims() {
	}

}
