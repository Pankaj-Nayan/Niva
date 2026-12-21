package com.niva.backend.identity.web;

import java.util.UUID;

import com.niva.backend.identity.domain.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

final class AuthDtos {

	private AuthDtos() {
	}

	record RegisterRequest(
			@NotBlank @Email @Size(max = 320) String email,
			@NotBlank @Size(min = 8, max = 72) String password,
			@NotBlank @Size(max = 100) String displayName) {
	}

	record LoginRequest(@NotBlank @Email @Size(max = 320) String email, @NotBlank @Size(max = 72) String password) {
	}

	record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
	}

	record UserResponse(UUID id, String email, String displayName, String role) {

		static UserResponse from(User user) {
			return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole().name());
		}

	}

}
