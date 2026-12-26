package com.niva.backend.receptionist.web;

import java.util.List;
import java.util.UUID;

import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.receptionist.application.DemoSignIn;
import com.niva.backend.receptionist.application.PatientDevices;
import com.niva.backend.receptionist.application.PatientDevices.MyDevice;
import com.niva.backend.receptionist.application.PatientVerification;
import com.niva.backend.receptionist.web.PatientDeviceCookies.PatientTokenResponse;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.security.ServiceTokens;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Patient devices", description = "Patients stay signed in on their own devices for 30 days after the last "
		+ "visit. The device's token is an HttpOnly cookie that is replaced at every use.")
class PatientDeviceController {

	private static final String SESSION = "/api/v1/public/hospitals/{slug}/session";

	private final PatientVerification verification;

	private final PatientDevices devices;

	private final PatientDeviceCookies cookies;

	private final DemoSignIn demo;

	PatientDeviceController(PatientVerification verification, PatientDevices devices, PatientDeviceCookies cookies,
			DemoSignIn demo) {
		this.verification = verification;
		this.devices = devices;
		this.cookies = cookies;
		this.demo = demo;
	}

	@Operation(summary = "Continue without a code", description = "Uses and replaces the cookie of a remembered device. "
			+ "Using a cookie whose successor was already used signs the device out.")
	@ApiResponse(responseCode = "200", description = "Signed in")
	@ApiResponse(responseCode = "204", description = "This device isn't signed in: verify the phone number")
	@SecurityRequirements
	@PostMapping(SESSION + "/resume")
	ResponseEntity<PatientTokenResponse> resume(@PathVariable String slug, @Valid @RequestBody ResumeRequest request,
			HttpServletRequest http) {
		HospitalInfo hospital = this.verification.hospital(slug, http.getRemoteAddr());
		String token = this.cookies.read(http);
		if (token == null) {
			return ResponseEntity.noContent().build();
		}
		return this.devices.resume(hospital.id(), token, request.language(),
					Boolean.TRUE.equals(request.newConversation()))
			.map(signedIn -> this.cookies.respond(slug, signedIn))
			.orElseGet(() -> this.cookies.removed(slug));
	}

	@Operation(summary = "Become a demo patient", description = "Only in a demo installation, for the patients listed with "
			+ "the hospital; 404 everywhere else. No code is needed. Whoever was signed in on this device is signed "
			+ "out, and the access log gets an entry.")
	@SecurityRequirements
	@PostMapping(SESSION + "/demo")
	ResponseEntity<PatientTokenResponse> demoSignIn(@PathVariable String slug,
			@Valid @RequestBody DemoSignInRequest request, HttpServletRequest http) {
		return this.cookies.respond(slug, this.demo.signIn(slug, request.patient(), request.language(),
				DeviceName.of(http.getHeader(HttpHeaders.USER_AGENT)), this.cookies.read(http), http.getRemoteAddr()));
	}

	@Operation(summary = "Sign out this device", description = "Works whether or not it is signed in.")
	@SecurityRequirements
	@PostMapping(SESSION + "/end")
	ResponseEntity<Void> end(@PathVariable String slug, HttpServletRequest http) {
		HospitalInfo hospital = this.verification.hospital(slug, http.getRemoteAddr());
		String token = this.cookies.read(http);
		if (token != null) {
			this.devices.forget(hospital.id(), token);
		}
		return this.cookies.removed(slug);
	}

	@Operation(summary = "List devices on which I am signed in")
	@GetMapping("/api/v1/my-care/devices")
	List<MyDevice> list(@AuthenticationPrincipal Jwt jwt) {
		return this.devices.list(sessionId(jwt));
	}

	@Operation(summary = "Sign out one of my devices", description = "Takes effect at once.")
	@DeleteMapping("/api/v1/my-care/devices/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void remove(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		this.devices.remove(sessionId(jwt), id);
	}

	private static UUID sessionId(Jwt jwt) {
		return UUID.fromString(jwt.getClaimAsString(ServiceTokens.SESSION_ID));
	}

	record DemoSignInRequest(@Schema(description = "The id of a demo patient", example = "nikhil") @NotBlank @Size(max = 40) String patient,
			@Schema(description = "Of the conversation") @NotNull Language language) {
	}

	record ResumeRequest(@Schema(description = "For a new conversation") @NotNull Language language,
			@Schema(description = "Don't go on with the latest one") Boolean newConversation) {
	}

}
