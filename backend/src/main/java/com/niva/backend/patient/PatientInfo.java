package com.niva.backend.patient;

import java.util.UUID;

import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;

/**
 * @param phone null once anonymized
 * @param language null if the patient has no choice of their own
 * @param anonymized the patient's data was deleted; only past appointments still refer to them
 */
public record PatientInfo(UUID id, @PersonalData String fullName, @PersonalData String phone,
		@PersonalData String email, Language language, boolean anonymized) {

	@Override
	public String toString() {
		return "PatientInfo[" + this.id + "]";
	}

}
