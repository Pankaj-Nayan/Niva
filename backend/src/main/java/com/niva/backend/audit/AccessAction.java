package com.niva.backend.audit;

public enum AccessAction {

	VIEWED,

	CREATED,

	CHANGED,

	BOOKED,

	MOVED,

	CANCELLED,

	COMPLETED,

	NO_SHOW,

	/** From the waiting room. */
	CALLED

}
