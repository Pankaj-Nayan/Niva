package com.niva.backend.patient;

import java.util.List;

/**
 * What another module stores about a patient, for requests of patients to get or delete their data. A
 * module that starts to store something about patients implements this.
 */
public interface PatientDataSource {

	/** Name of the part in the export, such as {@code appointments}. */
	String name();

	List<?> export(PatientInfo patient);

	/**
	 * Removes what tells who the patient is or why they came, in the caller's transaction. Throws a
	 * {@link com.niva.backend.shared.web.ConflictException} if that isn't possible yet.
	 */
	void erase(PatientInfo patient);

}
