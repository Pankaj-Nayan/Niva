package com.niva.backend.receptionist.domain;

/** How staff dealt with a case. No clinical findings: those belong in the medical record. */
public enum CareOutcome {

	/** Staff spoke to the caller. */
	CALLED_BACK,

	/** The caller was told to go to an emergency department or call 112. */
	SENT_TO_EMERGENCY,

	/** The caller came to the hospital. */
	ARRIVED,

	/** Nobody answered the call back. */
	NO_ANSWER,

	/** Not urgent after all. */
	FALSE_ALARM,

	OTHER

}
