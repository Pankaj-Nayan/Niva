package com.niva.backend.identity.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.niva.backend.identity.application.StaffService;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserStatus;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.security.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/staff")
@PreAuthorize("hasRole('HOSPITAL_ADMIN')")
@Tag(name = "Staff", description = "Staff accounts of the caller's hospital. Hospital admins only.")
class StaffController {

	private final StaffService staff;

	StaffController(StaffService staff) {
		this.staff = staff;
	}

	@Operation(summary = "List staff accounts")
	@GetMapping
	List<StaffResponse> list() {
		Set<UUID> withMfa = this.staff.withMfa();
		return this.staff.list()
			.stream()
			.map(user -> StaffResponse.from(user, withMfa.contains(user.getId())))
			.toList();
	}

	@Operation(summary = "Deactivate a doctor or receptionist",
			description = "Blocks login, ends all sessions and invalidates issued access tokens at once.")
	@PostMapping("/{id}/deactivate")
	StaffResponse deactivate(@PathVariable UUID id) {
		return StaffResponse.from(this.staff.deactivate(id), this.staff.withMfa().contains(id));
	}

	@Operation(summary = "Reactivate a deactivated account")
	@PostMapping("/{id}/reactivate")
	StaffResponse reactivate(@PathVariable UUID id) {
		return StaffResponse.from(this.staff.reactivate(id), this.staff.withMfa().contains(id));
	}

	@Operation(summary = "Remove the second login step of a colleague", description = "For a lost device without recovery "
			+ "codes. Ends all their sessions. Not possible for your own account.")
	@PostMapping("/{id}/reset-mfa")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resetMfa(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		this.staff.resetMfa(id, CurrentUser.from(jwt).id());
	}

	record StaffResponse(UUID id, String email, String displayName, Role role, UserStatus status,
			@Schema(description = "Logs in with a second step") boolean mfaEnabled) {

		static StaffResponse from(User user, boolean mfaEnabled) {
			return new StaffResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(),
					user.getStatus(), mfaEnabled);
		}

	}

}
