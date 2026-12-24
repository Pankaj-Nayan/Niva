package com.niva.backend.audit;

public enum AccessAction {

	VIEWED,

	/** Everything stored about a patient was handed out. */
	EXPORTED,

	CREATED,

	CHANGED,

	BOOKED,

	MOVED,

	CANCELLED,

	COMPLETED,

	NO_SHOW,

	/** From the waiting room. */
	CALLED,

	ANONYMIZED,

	/** A masked phone number or date of birth was shown in full, with a reason. */
	REVEALED

}
