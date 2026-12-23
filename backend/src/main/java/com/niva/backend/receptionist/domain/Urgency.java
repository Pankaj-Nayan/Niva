package com.niva.backend.receptionist.domain;

/** How urgent a conversation with the AI receptionist sounds. Decided by the AI service's rules. */
public enum Urgency {

	NONE,

	/** Staff should look at it soon; the assistant goes on. */
	MEDIUM,

	/** Staff take over at once; the assistant has stopped. */
	HIGH;

	public boolean isAbove(Urgency other) {
		return ordinal() > other.ordinal();
	}

	/** Unknown or missing values count as NONE: they can't lower what is stored. */
	public static Urgency parse(String value) {
		for (Urgency urgency : values()) {
			if (urgency.name().equals(value)) {
				return urgency;
			}
		}
		return NONE;
	}

}
