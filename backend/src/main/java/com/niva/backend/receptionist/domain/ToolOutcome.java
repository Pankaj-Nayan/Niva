package com.niva.backend.receptionist.domain;

public enum ToolOutcome {

	SUCCESS,

	/** Refused by a business rule or validation, for example because a slot was taken. */
	REJECTED,

	/** Failed unexpectedly. */
	ERROR

}
