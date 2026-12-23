package com.niva.backend.shared.security;

/**
 * Expressions for {@code @PreAuthorize}. Tenant endpoints name tenant roles explicitly, which also
 * keeps platform admins out: they run unfiltered and would see every hospital's rows.
 */
public final class Access {

	public static final String HOSPITAL_ADMIN = "hasRole('HOSPITAL_ADMIN')";

	/** Everyone who works at the hospital. */
	public static final String STAFF = "hasAnyRole('HOSPITAL_ADMIN', 'RECEPTIONIST', 'DOCTOR')";

	/** Those who register patients and book appointments. */
	public static final String FRONT_DESK = "hasAnyRole('HOSPITAL_ADMIN', 'RECEPTIONIST')";

	public static final String DOCTOR = "hasRole('DOCTOR')";

	/** Those alerted when a conversation with the AI receptionist sounds urgent. */
	public static final String URGENT_CARE = "hasAnyRole('HOSPITAL_ADMIN', 'RECEPTIONIST', 'NURSE')";

	/** Clinical staff, who enter what a patient was told to take. */
	public static final String MEDICINE = "hasAnyRole('DOCTOR', 'NURSE')";

	private Access() {
	}

}
