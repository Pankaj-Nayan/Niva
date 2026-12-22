package com.niva.backend.identity.web;

import java.util.List;
import java.util.UUID;

import com.niva.backend.identity.application.MfaService;
import com.niva.backend.identity.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

final class AuthDtos {

	private AuthDtos() {
	}

	record LoginRequest(@NotBlank @Email @Size(max = 320) String email, @NotBlank @Size(max = 72) String password) {
	}

	record PasswordResetRequest(@NotBlank @Email @Size(max = 320) String email) {
	}

	record NewPasswordRequest(@Schema(description = "The part after token= in the e-mailed link") @NotBlank @Size(max = 100) String token,
			@NotBlank @Size(min = 8, max = 72) String password) {

		@Override
		public String toString() {
			return "NewPasswordRequest[***]";
		}

	}

	record ChangePasswordRequest(@NotBlank @Size(max = 72) String currentPassword,
			@NotBlank @Size(min = 8, max = 72) String newPassword) {

		@Override
		public String toString() {
			return "ChangePasswordRequest[***]";
		}

	}

	record MfaChallengeResponse(@Schema(description = "VERIFY: enter a code. SETUP: set up an authenticator app first") MfaService.Step step,
			@Schema(description = "Needed for the next request") String challenge,
			@Schema(description = "Seconds") long expiresIn) {
	}

	record MfaSetupRequest(@NotBlank @Size(max = 100) String challenge) {

		@Override
		public String toString() {
			return "MfaSetupRequest[***]";
		}

	}

	record MfaCodeRequest(@NotBlank @Size(max = 100) String challenge, @NotBlank @Size(max = 40) String code) {

		@Override
		public String toString() {
			return "MfaCodeRequest[***]";
		}

	}

	record MfaSetupResponse(@Schema(description = "To type into the app") String secret,
			@Schema(description = "To show as a QR code") String uri) {
	}

	record MfaSetupDoneResponse(AuthResponse session, List<String> recoveryCodes) {
	}

	record AuthResponse(String accessToken, @Schema(example = "Bearer") String tokenType,
			@Schema(description = "Access-token lifetime in seconds") long expiresIn, UserResponse user) {
	}

	record UserResponse(UUID id, String email, String displayName,
			@Schema(example = "HOSPITAL_ADMIN") String role,
			@Schema(description = "Hospital (tenant) of the user; null for platform admins") UUID hospitalId) {

		static UserResponse from(User user) {
			return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole().name(),
					user.getHospitalId());
		}

	}

}
