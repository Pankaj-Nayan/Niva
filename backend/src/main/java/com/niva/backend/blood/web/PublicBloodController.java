package com.niva.backend.blood.web;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.niva.backend.blood.BloodFinder;
import com.niva.backend.blood.BloodFinder.Bank;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.ResourceNotFoundException;
import com.niva.backend.shared.web.TooManyRequestsException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Blood banks are public information: anyone may see a hospital's list, with where it comes from. */
@RestController
@Tag(name = "Blood Finder")
class PublicBloodController {

	private static final int REQUESTS_PER_MINUTE = 30;

	private final BloodFinder finder;

	private final HospitalDirectory hospitals;

	private final RateLimiter rateLimiter;

	PublicBloodController(BloodFinder finder, HospitalDirectory hospitals, RateLimiter rateLimiter) {
		this.finder = finder;
		this.hospitals = hospitals;
		this.rateLimiter = rateLimiter;
	}

	@Operation(summary = "List a hospital's blood banks", description = "No login needed. Each entry has its source "
			+ "and the day it was last verified.")
	@SecurityRequirements
	@GetMapping("/api/v1/public/hospitals/{slug}/blood-banks")
	List<PublicBank> publicBloodBanks(@PathVariable String slug, HttpServletRequest http) {
		if (!this.rateLimiter.tryAcquire("blood-banks:" + http.getRemoteAddr(), REQUESTS_PER_MINUTE,
				Duration.ofMinutes(1))) {
			throw new TooManyRequestsException();
		}
		HospitalInfo hospital = this.hospitals.findActiveBySlug(slug)
			.orElseThrow(() -> new ResourceNotFoundException("Hospital"));
		return TenantContext.callAs(TenantScope.hospital(hospital.id()), this.finder::banks)
			.stream()
			.map(PublicBank::from)
			.toList();
	}

	record PublicBank(UUID id, String name, String address, String district, String phone, boolean openAllDay,
			@Schema(description = "Degrees; null when the source doesn't say where the bank is") BigDecimal latitude,
			BigDecimal longitude, String source, LocalDate verifiedOn) {

		static PublicBank from(Bank bank) {
			return new PublicBank(bank.id(), bank.name(), bank.address(), bank.district(), bank.phone(),
					bank.openAllDay(), bank.latitude(), bank.longitude(), bank.source(), bank.verifiedOn());
		}

	}

}
