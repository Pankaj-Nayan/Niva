package com.niva.backend.identity.web;

import java.util.List;
import java.util.UUID;

import com.niva.backend.identity.application.StaffService;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserStatus;
import com.niva.backend.shared.security.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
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
		return this.staff.list().stream().map(StaffResponse::from).toList();
	}

	@Operation(summary = "Deactivate a doctor or receptionist",
			description = "Blocks login and ends all sessions. Access tokens already issued expire within 15 minutes.")
	@PostMapping("/{id}/deactivate")
	StaffResponse deactivate(@PathVariable UUID id) {
		return StaffResponse.from(this.staff.deactivate(id));
	}

	@Operation(summary = "Reactivate a deactivated account")
	@PostMapping("/{id}/reactivate")
	StaffResponse reactivate(@PathVariable UUID id) {
		return StaffResponse.from(this.staff.reactivate(id));
	}

	record StaffResponse(UUID id, String email, String displayName, Role role, UserStatus status) {

		static StaffResponse from(User user) {
			return new StaffResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(),
					user.getStatus());
		}

	}

}
