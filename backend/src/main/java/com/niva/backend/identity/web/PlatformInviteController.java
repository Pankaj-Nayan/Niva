package com.niva.backend.identity.web;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.niva.backend.identity.application.InviteService;
import com.niva.backend.identity.application.InviteService.Inviter;
import com.niva.backend.identity.web.InviteDtos.InviteAdminRequest;
import com.niva.backend.identity.web.InviteDtos.InviteResponse;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.security.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@RequestMapping("/api/v1/platform/hospitals/{hospitalId}/admin-invites")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
@Tag(name = "Platform: hospital admin invites", description = "Platform admins only.")
class PlatformInviteController {

	private final InviteService invites;

	private final Clock clock;

	PlatformInviteController(InviteService invites, Clock clock) {
		this.invites = invites;
		this.clock = clock;
	}

	@Operation(summary = "Invite another hospital administrator")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	InviteResponse invite(@PathVariable UUID hospitalId, @Valid @RequestBody InviteAdminRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return InviteResponse.from(this.invites.invite(Inviter.PLATFORM, hospitalId, request.email(),
				Role.HOSPITAL_ADMIN, null, CurrentUser.from(jwt).id()), this.clock.instant());
	}

	@Operation(summary = "List administrator invites of a hospital")
	@GetMapping
	List<InviteResponse> list(@PathVariable UUID hospitalId) {
		return this.invites.list(Inviter.PLATFORM, hospitalId)
			.stream()
			.map(invite -> InviteResponse.from(invite, this.clock.instant()))
			.toList();
	}

	@Operation(summary = "Send a new link to an invited administrator")
	@PostMapping("/{id}/resend")
	InviteResponse resend(@PathVariable UUID hospitalId, @PathVariable UUID id) {
		return InviteResponse.from(this.invites.resend(Inviter.PLATFORM, hospitalId, id), this.clock.instant());
	}

	@Operation(summary = "Revoke an administrator invite")
	@PostMapping("/{id}/revoke")
	InviteResponse revoke(@PathVariable UUID hospitalId, @PathVariable UUID id) {
		return InviteResponse.from(this.invites.revoke(Inviter.PLATFORM, hospitalId, id), this.clock.instant());
	}

}
