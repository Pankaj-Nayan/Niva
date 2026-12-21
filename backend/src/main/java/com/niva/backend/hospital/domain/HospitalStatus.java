package com.niva.backend.hospital.domain;

public enum HospitalStatus {

	/** Operating normally. */
	ACTIVE,

	/** Access suspended by the platform (for example, unpaid or offboarding). Data is retained. */
	SUSPENDED

}
