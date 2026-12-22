package com.niva.backend.doctor.domain;

public enum ExceptionKind {

	/** Not available although the weekly rules say so: leave, conference, public holiday. */
	TIME_OFF,

	/** Available in addition to the weekly rules. */
	EXTRA_HOURS

}
