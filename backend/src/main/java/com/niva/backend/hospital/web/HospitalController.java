package com.niva.backend.hospital.web;

import java.util.UUID;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.shared.security.Access;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/hospital")
@PreAuthorize(Access.STAFF)
@Tag(name = "Hospital")
class HospitalController {

	private final HospitalDirectory hospitals;

	HospitalController(HospitalDirectory hospitals) {
		this.hospitals = hospitals;
	}

	@Operation(summary = "Get the caller's own hospital")
	@GetMapping
	CurrentHospitalResponse current() {
		HospitalInfo hospital = this.hospitals.current();
		return new CurrentHospitalResponse(hospital.id(), hospital.name(), hospital.timeZone().getId());
	}

	record CurrentHospitalResponse(UUID id, String name,
			@Schema(description = "Appointment times are shown in this IANA time zone") String timeZone) {
	}

}
