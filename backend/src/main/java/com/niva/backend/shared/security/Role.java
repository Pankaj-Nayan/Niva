package com.niva.backend.shared.security;

/**
 * Platform-wide authorization roles. Carried in the JWT {@code roles} claim and mapped to
 * {@code ROLE_<name>} authorities, so modules can use {@code @PreAuthorize("hasRole('DOCTOR')")}.
 * <p>
 * Every role except {@link #PLATFORM_ADMIN} belongs to exactly one hospital (tenant).
 */
public enum Role {

	/** Operates the Niva platform across all hospitals. Has no hospital. */
	PLATFORM_ADMIN,

	/** Administers one hospital: departments, doctors, staff accounts, settings. */
	HOSPITAL_ADMIN,

	/** Clinician of one hospital: own schedule and appointments. */
	DOCTOR,

	/** Front-desk staff of one hospital: patients and appointments. */
	RECEPTIONIST,

	/** Nurse of one hospital: takes over urgent conversations of the AI receptionist. */
	NURSE;

	public boolean isTenantScoped() {
		return this != PLATFORM_ADMIN;
	}

}
