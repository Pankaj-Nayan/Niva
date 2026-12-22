package com.niva.backend.shared.security;

/** Custom claim names shared between the token issuer and the token verifier. */
public final class JwtClaims {

	/** User roles without the {@code ROLE_} prefix, e.g. {@code ["DOCTOR"]}. */
	public static final String ROLES = "roles";

	/** UUID of the hospital (tenant) the user belongs to. Absent for platform admins. */
	public static final String HOSPITAL_ID = "hospital_id";

	/** Token version of the account. The token is valid only while the account still has it. */
	public static final String VERSION = "ver";

	private JwtClaims() {
	}

}
