package com.niva.backend.hospital.web;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import com.niva.backend.hospital.application.HospitalAdministrationService;
import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.hospital.domain.HospitalStatus;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/hospitals")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
@Tag(name = "Platform: hospitals", description = "Tenant onboarding. Platform admins only.")
class HospitalAdminController {

	private final HospitalAdministrationService service;

	HospitalAdminController(HospitalAdministrationService service) {
		this.service = service;
	}

	@Operation(summary = "Create a hospital and invite its first administrator")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	HospitalResponse create(@Valid @RequestBody CreateHospitalRequest request, @AuthenticationPrincipal Jwt jwt) {
		return HospitalResponse.from(this.service.onboard(request.name(), request.slug(), request.contactEmail(),
				request.zoneId(), (request.language() != null) ? request.language() : Language.ENGLISH, request.adminEmail(), CurrentUser.from(jwt).id()));
	}

	@Operation(summary = "List hospitals")
	@GetMapping
	PageResponse<HospitalResponse> list(@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return PageResponse.of(this.service.list(page, size), HospitalResponse::from);
	}

	@Operation(summary = "Get a hospital")
	@GetMapping("/{id}")
	HospitalResponse get(@PathVariable UUID id) {
		return HospitalResponse.from(this.service.get(id));
	}

	@Operation(summary = "Activate or suspend a hospital",
			description = "Staff of a suspended hospital can neither log in nor refresh their session.")
	@PatchMapping("/{id}/status")
	HospitalResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeStatusRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return HospitalResponse.from(this.service.changeStatus(id, request.status(), CurrentUser.from(jwt).id()));
	}

	record CreateHospitalRequest(@NotBlank @Size(max = 200) String name,
			@Schema(description = "Unique, URL-safe identifier", example = "city-general") @NotBlank @Size(min = 3,
					max = 50) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*",
							message = "must contain only lower-case letters, digits and single hyphens") String slug,
			@NotBlank @Email @Size(max = 320) String contactEmail,
			@Schema(description = "IANA time zone, default Asia/Kolkata", example = "Asia/Kolkata") @Size(
					max = 64) String timeZone,
			@Schema(description = "Of messages to staff and patients, default ENGLISH") Language language,
			@Schema(description = "Receives the first HOSPITAL_ADMIN invite") @NotBlank @Email @Size(
					max = 320) String adminEmail) {

		@Schema(hidden = true)
		@AssertTrue(message = "must be a valid IANA time zone")
		public boolean isTimeZoneValid() {
			try {
				zoneId();
				return true;
			}
			catch (DateTimeException ex) {
				return false;
			}
		}

		ZoneId zoneId() {
			return ZoneId.of((this.timeZone != null && !this.timeZone.isBlank()) ? this.timeZone : "Asia/Kolkata");
		}

	}

	record ChangeStatusRequest(@NotNull HospitalStatus status) {
	}

	record HospitalResponse(UUID id, String name, String slug, String contactEmail, HospitalStatus status,
			String timeZone, Language language, Instant createdAt) {

		static HospitalResponse from(Hospital hospital) {
			return new HospitalResponse(hospital.getId(), hospital.getName(), hospital.getCode(),
					hospital.getContactEmail(), hospital.getStatus(), hospital.getTimeZone(), hospital.getLanguage(),
					hospital.getCreatedAt());
		}

	}

}
