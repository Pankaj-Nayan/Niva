package com.niva.backend.receptionist.domain;

/** Only staff move a case out of OPEN or ESCALATED, and only staff resolve it. */
public enum CareCaseState {

	/** Waits for a member of staff. */
	OPEN,

	/** Nobody took it in time: everyone is alerted again, hospital admins too. */
	ESCALATED,

	/** A member of staff deals with it. */
	TAKEN,

	RESOLVED;

	public boolean isOpen() {
		return this != RESOLVED;
	}

}
