package com.niva.backend.receptionist.domain;

public enum SessionChannel {

	/** A member of staff types what a caller says. */
	STAFF,

	/**
	 * A patient writes on the hospital's website, after verifying their phone number, or on WhatsApp or Telegram (see
	 * {@link SessionMedium}). On Telegram the number may be missing until the user shares it.
	 */
	PATIENT

}
