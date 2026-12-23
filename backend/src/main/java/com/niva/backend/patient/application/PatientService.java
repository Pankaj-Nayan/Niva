package com.niva.backend.patient.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.audit.AccessAction;
import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.patient.Relationship;
import com.niva.backend.patient.domain.Gender;
import com.niva.backend.patient.domain.Patient;
import com.niva.backend.patient.domain.PatientRepository;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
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

	private final int familySize;

	private final Clock clock;

	PatientService(PatientRepository patients, PhoneNumbers phoneNumbers, AccessTrail trail,
			PatientProperties properties, Clock clock) {
		this.patients = patients;
		this.phoneNumbers = phoneNumbers;
		this.trail = trail;
		this.familySize = properties.familySize();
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

	/**
	 * Registers a patient who is reached through the number of {@code guardianId}, with the consent of its holder.
	 * @param consentBy staff who recorded the consent; null if the caller gave it after verifying the number
	 */
	@Transactional
	public Patient addFamilyMember(UUID guardianId, PatientDetails details, Relationship relationship, UUID consentBy) {
		Patient guardian = this.patients.findByIdForUpdate(guardianId) // counted once at a time
			.filter(found -> !found.isAnonymized())
			.orElseThrow(() -> new ResourceNotFoundException("Patient"));
		if (guardian.isFamilyMember()) {
			throw new InvalidRequestException("Add family members to the patient whose phone number reaches them");
		}
		if (this.patients.findByGuardianAndAnonymizedAtIsNullOrderByFullName(guardian).size() >= this.familySize) {
			throw new ConflictException("No more than " + this.familySize + " family members can share a number");
		}
		Patient member = Patient.create(this.clock.instant());
		member.joinFamily(guardian, relationship, consentBy, this.clock.instant());
		return save(member, details.withoutPhone(), AccessAction.CREATED);
	}

	/** The holder of the number that reaches the patient, then the family members it reaches. */
	@Transactional(readOnly = true)
	public List<Patient> family(UUID id) {
		Patient patient = get(id);
		Patient holder = (patient.getGuardian() != null) ? patient.getGuardian() : patient;
		List<Patient> family = new ArrayList<>();
		family.add(holder);
		family.addAll(this.patients.findByGuardianAndAnonymizedAtIsNullOrderByFullName(holder));
		return family;
	}

	private Patient save(Patient patient, PatientDetails details, AccessAction action) {
		boolean noPhone = details.phone() == null || details.phone().isBlank();
		if (noPhone && !patient.isFamilyMember()) {
			throw new InvalidRequestException("The phone number is needed");
		}
		String phone = noPhone ? null : this.phoneNumbers.normalize(details.phone());
		boolean taken = phone != null && this.patients.findByPhone(phone)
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

		public PatientDetails withoutPhone() {
			return new PatientDetails(this.fullName, null, this.email, this.dateOfBirth, this.gender, this.notes,
					this.language);
		}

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
