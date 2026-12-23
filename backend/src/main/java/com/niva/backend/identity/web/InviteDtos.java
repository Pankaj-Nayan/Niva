package com.niva.backend.identity.web;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.identity.domain.Invite;
import com.niva.backend.identity.domain.InviteStatus;
import com.niva.backend.shared.security.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

final class InviteDtos {

	private InviteDtos() {
	}

	record InviteStaffRequest(@NotBlank @Email @Size(max = 320) String email,
			@Schema(description = "DOCTOR, RECEPTIONIST or NURSE") @NotNull Role role,
			@Schema(description = "Doctors only: creates a doctor profile in this department on acceptance") UUID departmentId) {
	}

	record InviteAdminRequest(@NotBlank @Email @Size(max = 320) String email) {
	}

	record AcceptInviteRequest(@NotBlank @Size(max = 100) String token,
			@NotBlank @Size(max = 100) String displayName, @NotBlank @Size(min = 8, max = 72) String password) {

		@Override
		public String toString() {
			return "AcceptInviteRequest[***]";
		}

	}

	record InviteResponse(UUID id, String email, Role role, UUID departmentId, InviteStatus status, Instant expiresAt,
			Instant createdAt) {

		static InviteResponse from(Invite invite, Instant now) {
			return new InviteResponse(invite.getId(), invite.getEmail(), invite.getRole(), invite.getDepartmentId(),
					invite.status(now), invite.getExpiresAt(), invite.getCreatedAt());
		}

	}

}
