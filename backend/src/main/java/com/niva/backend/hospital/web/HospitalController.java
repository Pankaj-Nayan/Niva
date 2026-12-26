package com.niva.backend.hospital.web;

import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.hospital.application.HospitalAdministrationService;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/hospital")
@PreAuthorize(Access.STAFF)
@Tag(name = "Hospital")
class HospitalController {

	private final HospitalDirectory hospitals;

	private final HospitalAdministrationService administration;

	private final boolean demo;

	HospitalController(HospitalDirectory hospitals, HospitalAdministrationService administration,
			Environment environment) {
		this.hospitals = hospitals;
		this.administration = administration;
		this.demo = environment.acceptsProfiles(Profiles.of("demo"));
	}

	@Operation(summary = "Get the caller's own hospital")
	@GetMapping
	CurrentHospitalResponse current() {
		HospitalInfo hospital = this.hospitals.current();
		return new CurrentHospitalResponse(hospital.id(), hospital.name(), hospital.slug(), hospital.timeZone().getId(),
				hospital.language(), this.demo);
	}

	@Operation(summary = "Change the language of messages", description = "Applies to staff, and to patients "
			+ "without a language of their own. Hospital admins only.")
	@PutMapping("/language")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	CurrentHospitalResponse changeLanguage(@Valid @RequestBody ChangeLanguageRequest request) {
		this.administration.changeLanguage(TenantContext.requireHospitalId(), request.language());
		return current();
	}

	record ChangeLanguageRequest(@NotNull Language language) {
	}

	record CurrentHospitalResponse(UUID id, String name,
			@Schema(description = "Names the hospital in the address of its public chat") String slug,
			@Schema(description = "Appointment times are shown in this IANA time zone") String timeZone,
			@Schema(description = "Of messages to staff and patients") Language language,
			@Schema(description = "This installation runs with invented demo data") boolean demo) {
	}

}
