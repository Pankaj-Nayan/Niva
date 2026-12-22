package com.niva.backend.receptionist.domain;

public enum SessionStatus {

	ACTIVE,

	/** Waits for a member of staff to take over. */
	HANDOFF,

	ENDED

}
