package com.niva.backend.shared.security;

/** Custom claim names shared between the token issuer and the token verifier. */
public final class JwtClaims {

	/** User roles without the {@code ROLE_} prefix, e.g. {@code ["DOCTOR"]}. */
	public static final String ROLES = "roles";

	/** UUID of the hospital (tenant) the user belongs to. Absent for platform admins. */
	public static final String HOSPITAL_ID = "hospital_id";

	private JwtClaims() {
	}

}
