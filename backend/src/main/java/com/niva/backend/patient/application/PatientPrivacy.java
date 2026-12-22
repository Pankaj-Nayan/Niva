package com.niva.backend.patient.application;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.audit.AccessAction;
import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.patient.domain.Patient;
import com.niva.backend.patient.domain.PatientRepository;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Requests of patients to get or delete what the hospital stores about them. */
@Service
public class PatientPrivacy {

	private final PatientRepository patients;

	private final List<PatientDataSource> sources;

	private final AccessTrail trail;

	private final Clock clock;

	PatientPrivacy(PatientRepository patients, List<PatientDataSource> sources, AccessTrail trail, Clock clock) {
		this.patients = patients;
		this.sources = sources;
		this.trail = trail;
		this.clock = clock;
	}

	@Transactional
	public PatientData export(UUID id) {
		Patient patient = lock(id);
		PatientInfo info = PatientRecords.toInfo(patient);
		Map<String, List<?>> records = new LinkedHashMap<>();
		this.sources.forEach(source -> records.put(source.name(), source.export(info)));
		this.trail.changed(AccessAction.EXPORTED, AccessedRecord.patient(id));
		return new PatientData(patient, records);
	}

	/** Can't be undone. The lock keeps new bookings out until it is done. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void anonymize(UUID id) {
		Patient patient = lock(id);
		PatientInfo info = PatientRecords.toInfo(patient);
		this.sources.forEach(source -> source.erase(info));
		patient.anonymize(this.clock.instant());
		this.trail.changed(AccessAction.ANONYMIZED, AccessedRecord.patient(id));
	}

	private Patient lock(UUID id) {
		return this.patients.findByIdForUpdate(id)
			.filter(patient -> !patient.isAnonymized())
			.orElseThrow(() -> new ResourceNotFoundException("Patient"));
	}

	/** @param records by the name of their {@link PatientDataSource} */
	public record PatientData(Patient patient, Map<String, List<?>> records) {

		@Override
		public String toString() {
			return "PatientData[***]";
		}

	}

}
