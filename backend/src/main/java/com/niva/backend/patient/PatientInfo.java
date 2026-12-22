package com.niva.backend.patient;

import java.util.UUID;

import com.niva.backend.shared.privacy.PersonalData;

public record PatientInfo(UUID id, @PersonalData String fullName, @PersonalData String phone,
		@PersonalData String email) {

	@Override
	public String toString() {
		return "PatientInfo[" + this.id + "]";
	}

}
