package com.niva.backend.patient.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.audit.AccessAction;
import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.patient.domain.Gender;
import com.niva.backend.patient.domain.Patient;
import com.niva.backend.patient.domain.PatientRepository;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PatientService {

	/** Fewer digits would match far too many numbers. */
	private static final int MIN_PHONE_DIGITS = 3;

	private final PatientRepository patients;

	private final PhoneNumbers phoneNumbers;

	private final AccessTrail trail;

	private final Clock clock;

	PatientService(PatientRepository patients, PhoneNumbers phoneNumbers, AccessTrail trail, Clock clock) {
		this.patients = patients;
		this.phoneNumbers = phoneNumbers;
		this.trail = trail;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Patient get(UUID id) {
		return this.patients.findOneById(id)
			.filter(patient -> !patient.isAnonymized())
			.orElseThrow(() -> new ResourceNotFoundException("Patient"));
	}

	@Transactional(readOnly = true)
	public Optional<Patient> findByPhone(String phone) {
		return this.patients.findByPhone(this.phoneNumbers.normalize(phone));
	}

	/** Matches part of the name or, if the query contains digits, part of the phone number. */
	@Transactional(readOnly = true)
	public Page<Patient> search(String query, int page, int size) {
		String text = (query != null) ? query.strip() : "";
		String digits = text.replaceAll("[^0-9]", "").replaceFirst("^0+", "");
		String phonePattern = (digits.length() >= MIN_PHONE_DIGITS) ? "%" + digits + "%" : null;
		return this.patients.search("%" + text.replaceAll("([!%_])", "!$1") + "%", phonePattern,
				PageRequest.of(page, size, Sort.by("fullName", "id")));
	}

	@Transactional
	public Patient create(PatientDetails details) {
		return save(Patient.create(this.clock.instant()), details, AccessAction.CREATED);
	}

	@Transactional
	public Patient update(UUID id, PatientDetails details) {
		return save(get(id), details, AccessAction.CHANGED);
	}

	private Patient save(Patient patient, PatientDetails details, AccessAction action) {
		String phone = this.phoneNumbers.normalize(details.phone());
		boolean taken = this.patients.findByPhone(phone)
			.filter(other -> !other.getId().equals(patient.getId()))
			.isPresent();
		if (taken) {
			throw new PhoneTakenException();
		}
		patient.update(details.fullName(), phone, blankToNull(details.email()), details.dateOfBirth(),
				details.gender(), blankToNull(details.notes()), details.language());
		try {
			this.patients.saveAndFlush(patient);
		}
		catch (DataIntegrityViolationException ex) {
			throw new PhoneTakenException(); // concurrent registration with the same number
		}
		this.trail.changed(action, AccessedRecord.patient(patient.getId()));
		return patient;
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

	public record PatientDetails(@PersonalData String fullName, @PersonalData String phone, @PersonalData String email,
			@PersonalData LocalDate dateOfBirth, @PersonalData Gender gender, @PersonalData String notes,
			Language language) {

		@Override
		public String toString() {
			return "PatientDetails[***]";
		}

	}

	public static class PhoneTakenException extends ConflictException {

		public PhoneTakenException() {
			super("A patient with this phone number already exists");
		}

	}

}
