package com.niva.backend.patient;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.niva.backend.patient.application.PatientService;
import com.niva.backend.patient.application.PatientService.PatientDetails;
import com.niva.backend.patient.application.PhoneNumbers;
import com.niva.backend.patient.domain.Patient;
import com.niva.backend.patient.domain.PatientRepository;
import com.niva.backend.shared.i18n.Language;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Patients of the current hospital, for other modules. */
@Service
@Transactional(readOnly = true)
public class PatientDirectory {

	private final PatientRepository patients;

	private final PatientService service;

	private final PhoneNumbers phoneNumbers;

	PatientDirectory(PatientRepository patients, PatientService service, PhoneNumbers phoneNumbers) {
		this.patients = patients;
		this.service = service;
		this.phoneNumbers = phoneNumbers;
	}

	public Optional<PatientInfo> find(UUID id) {
		return this.patients.findOneById(id).map(PatientDirectory::toInfo);
	}

	/** Locks the patient until the caller's transaction ends, for limits per patient. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void lock(UUID id) {
		this.patients.findByIdForUpdate(id);
	}

	public Map<UUID, PatientInfo> findAll(Collection<UUID> ids) {
		return this.patients.findAllById(ids)
			.stream()
			.map(PatientDirectory::toInfo)
			.collect(Collectors.toMap(PatientInfo::id, Function.identity()));
	}

	/** E.164, as in {@link PatientInfo#phone()}. Rejects what can't be a phone number. */
	public String normalizePhone(String phone) {
		return this.phoneNumbers.normalize(phone);
	}

	public Optional<PatientInfo> findByPhone(String phone) {
		return this.service.findByPhone(phone).map(PatientDirectory::toInfo);
	}

	/**
	 * The phone number decides. An existing record is returned unchanged, whatever its name.
	 * @param language for a new record; null for the hospital's
	 */
	@Transactional
	public FindOrCreateResult findOrCreate(String fullName, String phone, Language language) {
		Optional<Patient> existing = this.service.findByPhone(phone);
		if (existing.isPresent()) {
			return new FindOrCreateResult(toInfo(existing.get()), false);
		}
		return new FindOrCreateResult(
				toInfo(this.service.create(new PatientDetails(fullName, phone, null, null, null, null, language))), true);
	}

	private static PatientInfo toInfo(Patient patient) {
		return new PatientInfo(patient.getId(), patient.getFullName(), patient.getPhone(), patient.getEmail(),
				patient.getLanguage());
	}

	public record FindOrCreateResult(PatientInfo patient, boolean created) {
	}

}
