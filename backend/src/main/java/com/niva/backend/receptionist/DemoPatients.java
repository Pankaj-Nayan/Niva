package com.niva.backend.receptionist;

import java.util.List;

import com.niva.backend.shared.i18n.Language;

/**
 * Made-up patients a visitor may become without a code, to try the patient pages. Implemented only by the demo
 * data, which exists only with the {@code demo} profile: without an implementation nobody is offered and
 * signing in this way is refused.
 */
public interface DemoPatients {

	/** @param hospitalCode of the hospital's public address; none for any but the demo hospital */
	List<DemoPatient> of(String hospitalCode);

	/** @param id a short name for the public API, not the id of the patient record */
	record DemoPatient(String id, String name, String phone, Language language, Story story) {
	}

	/** What there is to see for a patient. */
	enum Story {

		/** An appointment ahead, to move or cancel. */
		VISIT,
		/** Medicines to mark as taken. */
		MEDICINES,
		/** Looks after a family member under their own number. */
		FAMILY,
		/** Registered, with nothing booked by the demo data. */
		NEW

	}

}
