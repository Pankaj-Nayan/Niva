package com.niva.backend.patient.application;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.niva.backend.audit.PatientNames;
import com.niva.backend.patient.domain.Patient;
import com.niva.backend.patient.domain.PatientRepository;

import org.springframework.stereotype.Component;

@Component
class PatientRecordNames implements PatientNames {

	private final PatientRepository patients;

	PatientRecordNames(PatientRepository patients) {
		this.patients = patients;
	}

	@Override
	public Map<UUID, String> namesOf(Collection<UUID> ids) {
		return this.patients.findAllById(ids)
			.stream()
			.filter(patient -> !patient.isAnonymized())
			.collect(Collectors.toMap(Patient::getId, Patient::getFullName));
	}

}
