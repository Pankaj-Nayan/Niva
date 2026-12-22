package com.niva.backend.identity.web;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.niva.backend.identity.application.InviteService;
import com.niva.backend.identity.application.InviteService.Inviter;
import com.niva.backend.identity.web.AuthDtos.UserResponse;
import com.niva.backend.identity.web.InviteDtos.AcceptInviteRequest;
import com.niva.backend.identity.web.InviteDtos.InviteResponse;
import com.niva.backend.identity.web.InviteDtos.InviteStaffRequest;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/invites")
@Tag(name = "Staff invites", description = "Hospital admins invite doctors and receptionists into their own hospital.")
class InviteController {

	private final InviteService invites;

	private final Clock clock;

	InviteController(InviteService invites, Clock clock) {
		this.invites = invites;
		this.clock = clock;
	}

	@Operation(summary = "Invite a doctor or receptionist")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('HOSPITAL_ADMIN')")
	InviteResponse invite(@Valid @RequestBody InviteStaffRequest request, @AuthenticationPrincipal Jwt jwt) {
		return InviteResponse.from(this.invites.invite(Inviter.HOSPITAL, TenantContext.requireHospitalId(),
				request.email(), request.role(), request.departmentId(), CurrentUser.from(jwt).id()), this.clock.instant());
	}

	@Operation(summary = "List staff invites of the hospital")
	@GetMapping
	@PreAuthorize("hasRole('HOSPITAL_ADMIN')")
	List<InviteResponse> list() {
		return this.invites.list(Inviter.HOSPITAL, TenantContext.requireHospitalId())
			.stream()
			.map(invite -> InviteResponse.from(invite, this.clock.instant()))
			.toList();
	}

	@Operation(summary = "Send a new link", description = "Restarts the validity period. Earlier links stop working.")
	@PostMapping("/{id}/resend")
	@PreAuthorize("hasRole('HOSPITAL_ADMIN')")
	InviteResponse resend(@PathVariable UUID id) {
		return InviteResponse.from(this.invites.resend(Inviter.HOSPITAL, TenantContext.requireHospitalId(), id),
				this.clock.instant());
	}

	@Operation(summary = "Revoke a pending invite")
	@PostMapping("/{id}/revoke")
	@PreAuthorize("hasRole('HOSPITAL_ADMIN')")
	InviteResponse revoke(@PathVariable UUID id) {
		return InviteResponse.from(this.invites.revoke(Inviter.HOSPITAL, TenantContext.requireHospitalId(), id),
				this.clock.instant());
	}

	@Operation(summary = "Accept an invite", description = "Public. Creates the account with the invite's email, "
			+ "role and hospital. The token works once. Rate limited per client.")
	@SecurityRequirements
	@PostMapping("/accept")
	@ResponseStatus(HttpStatus.CREATED)
	UserResponse accept(@Valid @RequestBody AcceptInviteRequest request, HttpServletRequest http) {
		return UserResponse.from(this.invites.accept(request.token(), request.displayName(), request.password(),
				http.getRemoteAddr()));
	}

}
