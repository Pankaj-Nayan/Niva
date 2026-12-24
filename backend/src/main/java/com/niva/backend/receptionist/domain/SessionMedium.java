package com.niva.backend.receptionist.domain;

/** Where a patient writes from. All of them are {@link SessionChannel#PATIENT} conversations. */
public enum SessionMedium {

	/** The hospital's website; also every staff conversation. */
	WEB,

	WHATSAPP,

	/** Without a number the user shared, the assistant can't reach any appointment. */
	TELEGRAM

}
