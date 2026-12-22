package com.niva.backend.identity.web;

import com.niva.backend.identity.application.StaffService;
import com.niva.backend.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/users")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
@Tag(name = "Platform administration")
class PlatformUserController {

	private final StaffService staff;

	PlatformUserController(StaffService staff) {
		this.staff = staff;
	}

	@Operation(summary = "Remove the second login step of an administrator", description = "For a lost device without "
			+ "recovery codes. Verify who is asking by another channel first. Not possible for your own account.")
	@PostMapping("/reset-mfa")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resetMfa(@Valid @RequestBody ResetMfaRequest request, @AuthenticationPrincipal Jwt jwt) {
		this.staff.resetMfaByPlatform(request.email(), CurrentUser.from(jwt).id());
	}

	record ResetMfaRequest(@NotBlank @Email @Size(max = 320) String email) {
	}

}
