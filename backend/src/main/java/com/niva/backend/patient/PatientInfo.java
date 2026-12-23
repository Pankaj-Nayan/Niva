package com.niva.backend.patient;

import java.util.UUID;

import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;

/**
 * @param phone the patient's own number; null for a family member and once anonymized
 * @param language null if the patient has no choice of their own
 * @param anonymized the patient's data was deleted; only past appointments still refer to them
 * @param contactPhone where messages go: {@code phone}, or for a family member the number of their guardian
 * @param guardianId for a family member: the patient whose number reaches them; otherwise null
 * @param relationship of a family member to the guardian; otherwise null
 */
public record PatientInfo(UUID id, @PersonalData String fullName, @PersonalData String phone,
		@PersonalData String email, Language language, boolean anonymized, @PersonalData String contactPhone,
		UUID guardianId, Relationship relationship) {

	@Override
	public String toString() {
		return "PatientInfo[" + this.id + "]";
	}

}
