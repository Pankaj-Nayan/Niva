package com.niva.backend.patient;

import java.util.UUID;

import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;

/** @param language null if the patient has no choice of their own */
public record PatientInfo(UUID id, @PersonalData String fullName, @PersonalData String phone,
		@PersonalData String email, Language language) {

	@Override
	public String toString() {
		return "PatientInfo[" + this.id + "]";
	}

}
