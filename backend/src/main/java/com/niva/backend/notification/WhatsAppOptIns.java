package com.niva.backend.notification;

/**
 * Numbers whose holder agreed to get the current hospital's messages on WhatsApp. Without it, messages go by
 * SMS. Only a hash of the number is stored.
 */
public interface WhatsAppOptIns {

	/** @param phone E.164 */
	boolean isOptedIn(String phone);

	/** The holder of the verified number agreed. */
	void optIn(String phone);

	void optOut(String phone);

	/** Whether the hospital sends on WhatsApp at all, so that patients are offered the choice. */
	boolean isOffered();

}
