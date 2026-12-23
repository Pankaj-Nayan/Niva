package com.niva.backend.patient.application;

import com.niva.backend.patient.PatientInfo;
import com.niva.backend.patient.domain.Patient;

public final class PatientRecords {

	private PatientRecords() {
	}

	public static PatientInfo toInfo(Patient patient) {
		return new PatientInfo(patient.getId(), patient.getFullName(), patient.getPhone(), patient.getEmail(),
				patient.getLanguage(), patient.isAnonymized(), patient.contactPhone(),
				(patient.getGuardian() != null) ? patient.getGuardian().getId() : null, patient.getRelationship());
	}

}
