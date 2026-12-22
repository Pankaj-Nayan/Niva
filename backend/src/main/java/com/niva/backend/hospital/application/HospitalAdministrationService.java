package com.niva.backend.hospital.application;

import java.time.Clock;
import java.time.ZoneId;
import java.util.UUID;

import com.niva.backend.hospital.HospitalOnboarded;
import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.hospital.domain.HospitalRepository;
import com.niva.backend.hospital.domain.HospitalStatus;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Platform-admin use cases on the tenant registry. */
@Service
public class HospitalAdministrationService {

	private static final Logger log = LoggerFactory.getLogger(HospitalAdministrationService.class);

	private final HospitalRepository hospitals;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	HospitalAdministrationService(HospitalRepository hospitals, ApplicationEventPublisher events, Clock clock) {
		this.hospitals = hospitals;
		this.events = events;
		this.clock = clock;
	}

	/** Creates the hospital and, through {@link HospitalOnboarded}, its first admin invite. */
	@Transactional
	public Hospital onboard(String name, String slug, String contactEmail, ZoneId timeZone, Language language,
			String adminEmail, UUID createdBy) {
		if (this.hospitals.existsByCode(slug)) {
			throw new SlugTakenException();
		}
		Hospital hospital;
		try {
			Hospital created = Hospital.create(slug, name, contactEmail, timeZone, this.clock.instant());
			created.changeLanguage(language);
			hospital = this.hospitals.saveAndFlush(created);
		}
		catch (DataIntegrityViolationException ex) {
			throw new SlugTakenException(); // concurrent creation with the same slug
		}
		this.events.publishEvent(new HospitalOnboarded(hospital.getId(), adminEmail, createdBy));
		log.info("Hospital {} onboarded by {}", hospital.getId(), createdBy);
		return hospital;
	}

	@Transactional(readOnly = true)
	public Page<Hospital> list(int page, int size) {
		return this.hospitals.findAll(PageRequest.of(page, size, Sort.by("name", "id")));
	}

	@Transactional(readOnly = true)
	public Hospital get(UUID id) {
		return this.hospitals.findById(id).orElseThrow(HospitalNotFoundException::new);
	}

	@Transactional
	public Hospital changeStatus(UUID id, HospitalStatus status, UUID changedBy) {
		Hospital hospital = get(id);
		hospital.changeStatus(status);
		log.info("Hospital {} set to {} by {}", id, status, changedBy);
		return hospital;
	}

	/** For the hospital's own administrators. */
	@Transactional
	public void changeLanguage(UUID id, Language language) {
		get(id).changeLanguage(language);
	}

	public static class SlugTakenException extends ApiException {

		public SlugTakenException() {
			super(HttpStatus.CONFLICT, "A hospital with this slug already exists");
		}

	}

	public static class HospitalNotFoundException extends ApiException {

		public HospitalNotFoundException() {
			super(HttpStatus.NOT_FOUND, "Hospital not found");
		}

	}

}
