package com.niva.backend.audit;

/** Why a member of staff revealed a masked phone number or date of birth. Kept in the access log. */
public enum RevealReason {

	CALLING_PATIENT,

	CONFIRMING_IDENTITY,

	BOOKING,

	UPDATING_DETAILS,

	OTHER

}
