package com.niva.backend.identity.web;

import java.time.Duration;
import java.util.UUID;

import com.niva.backend.identity.application.AuthService;
import com.niva.backend.identity.application.AuthService.AuthResult;
import com.niva.backend.identity.application.AuthService.LoginResult;
import com.niva.backend.identity.application.AuthService.MfaSetupResult;
import com.niva.backend.identity.application.IdentityExceptions.InvalidRefreshTokenException;
import com.niva.backend.identity.application.IdentityProperties;
import com.niva.backend.identity.application.MfaService;
import com.niva.backend.identity.application.PasswordResetService;
import com.niva.backend.identity.web.AuthDtos.AuthResponse;
import com.niva.backend.identity.web.AuthDtos.ChangePasswordRequest;
import com.niva.backend.identity.web.AuthDtos.LoginRequest;
import com.niva.backend.identity.web.AuthDtos.MfaChallengeResponse;
import com.niva.backend.identity.web.AuthDtos.MfaCodeRequest;
import com.niva.backend.identity.web.AuthDtos.MfaSetupDoneResponse;
import com.niva.backend.identity.web.AuthDtos.MfaSetupRequest;
import com.niva.backend.identity.web.AuthDtos.MfaSetupResponse;
import com.niva.backend.identity.web.AuthDtos.NewPasswordRequest;
import com.niva.backend.identity.web.AuthDtos.PasswordResetRequest;
import com.niva.backend.identity.web.AuthDtos.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

/**
 * Access token goes in the JSON body (the client keeps it in memory); the refresh token only
 * ever travels in an HttpOnly, SameSite=Strict cookie scoped to {@code /api/v1/auth}.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Login and token lifecycle. Accounts are provisioned, not self-registered.")
@SecurityRequirements // public: these endpoints authenticate via credentials or the refresh cookie
class AuthController {

	private final AuthService authService;

	private final PasswordResetService passwordResets;

	private final IdentityProperties properties;

	private final IdentityProperties.RefreshCookie cookieSettings;

	AuthController(AuthService authService, PasswordResetService passwordResets, IdentityProperties properties) {
		this.authService = authService;
		this.passwordResets = passwordResets;
		this.properties = properties;
		this.cookieSettings = properties.refreshCookie();
	}

	@Operation(summary = "Log in with email and password", description = "Returns an access token and sets the refresh-token cookie. 202 with a challenge if a second step is needed. 401 on bad credentials, 429 when throttled.")
	@ApiResponse(responseCode = "200", description = "Logged in", content = @Content(schema = @Schema(implementation = AuthResponse.class)))
	@ApiResponse(responseCode = "202", description = "Second step needed", content = @Content(schema = @Schema(implementation = MfaChallengeResponse.class)))
	@PostMapping("/login")
	ResponseEntity<?> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
		return respond(this.authService.login(request.email(), request.password(), http.getRemoteAddr()));
	}

	@Operation(summary = "Second step: enter a code", description = "From the authenticator app, or a recovery code. A recovery code removes the lost device, and the answer is 202 with a challenge to set up a new one.")
	@ApiResponse(responseCode = "200", description = "Logged in", content = @Content(schema = @Schema(implementation = AuthResponse.class)))
	@ApiResponse(responseCode = "202", description = "Set up a new device", content = @Content(schema = @Schema(implementation = MfaChallengeResponse.class)))
	@PostMapping("/mfa/verify")
	ResponseEntity<?> verifyMfa(@Valid @RequestBody MfaCodeRequest request, HttpServletRequest http) {
		return respond(this.authService.verifyMfa(request.challenge(), request.code(), http.getRemoteAddr()));
	}

	@Operation(summary = "Second step: get a secret for the authenticator app", description = "For a challenge with step SETUP. Each call replaces the secret.")
	@PostMapping("/mfa/setup")
	ResponseEntity<MfaSetupResponse> beginMfaSetup(@Valid @RequestBody MfaSetupRequest request) {
		MfaService.Setup setup = this.authService.beginMfaSetup(request.challenge());
		return ResponseEntity.ok()
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(new MfaSetupResponse(setup.secret(), setup.uri()));
	}

	@Operation(summary = "Second step: finish the setup", description = "With the first code of the app. Logs in and returns the recovery codes, which can't be shown again.")
	@PostMapping("/mfa/setup/confirm")
	ResponseEntity<MfaSetupDoneResponse> confirmMfaSetup(@Valid @RequestBody MfaCodeRequest request,
			HttpServletRequest http) {
		MfaSetupResult result = this.authService.confirmMfaSetup(request.challenge(), request.code(),
				http.getRemoteAddr());
		return withSession(result.session()).body(new MfaSetupDoneResponse(body(result.session()), result.recoveryCodes()));
	}

	@Operation(summary = "Rotate the refresh token", description = "Uses the refresh-token cookie. Reusing an already rotated token revokes the whole session.")
	@PostMapping("/refresh")
	ResponseEntity<AuthResponse> refresh(HttpServletRequest http) {
		String rawToken = readRefreshCookie(http);
		if (rawToken == null) {
			throw new InvalidRefreshTokenException();
		}
		return respond(this.authService.refresh(rawToken));
	}

	@Operation(summary = "Log out", description = "Revokes the session behind the refresh-token cookie and clears the cookie.")
	@PostMapping("/logout")
	ResponseEntity<Void> logout(HttpServletRequest http) {
		String rawToken = readRefreshCookie(http);
		if (rawToken != null) {
			this.authService.logout(rawToken);
		}
		return ResponseEntity.noContent()
			.header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString())
			.build();
	}

	@Operation(summary = "Ask for a password-reset link", description = "Always 202, whether or not the address has an account. The link works once, for one hour. Rate limited per address and per client.")
	@PostMapping("/password-reset")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void requestPasswordReset(@Valid @RequestBody PasswordResetRequest request, HttpServletRequest http) {
		this.passwordResets.request(request.email(), http.getRemoteAddr());
	}

	@Operation(summary = "Choose a new password", description = "Uses the token from the link once. Ends all sessions of the account.")
	@PostMapping("/password-reset/confirm")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void confirmPasswordReset(@Valid @RequestBody NewPasswordRequest request, HttpServletRequest http) {
		this.passwordResets.confirm(request.token(), request.password(), http.getRemoteAddr());
	}

	@Operation(summary = "Change your own password", description = "Ends all your other sessions. Returns new tokens, like a login. 400 if the current password is wrong, 429 after too many attempts.")
	@SecurityRequirement(name = "bearerAuth")
	@PostMapping("/password")
	ResponseEntity<AuthResponse> changePassword(@Valid @RequestBody ChangePasswordRequest request,
			@AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
		return respond(this.authService.changePassword(UUID.fromString(jwt.getSubject()),
				request.currentPassword(), request.newPassword(), http.getRemoteAddr()));
	}

	private ResponseEntity<AuthResponse> respond(AuthResult result) {
		return withSession(result).body(body(result));
	}

	private ResponseEntity<?> respond(LoginResult result) {
		if (result.session() != null) {
			return respond(result.session());
		}
		MfaService.Challenge challenge = result.challenge();
		return ResponseEntity.accepted()
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(new MfaChallengeResponse(challenge.step(), challenge.token(), challenge.validFor().toSeconds()));
	}

	private AuthResponse body(AuthResult result) {
		return new AuthResponse(result.accessToken(), "Bearer", this.properties.accessTokenTtl().toSeconds(),
				UserResponse.from(result.user()));
	}

	private ResponseEntity.BodyBuilder withSession(AuthResult result) {
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE,
					refreshCookie(result.refreshToken(), this.properties.refreshTokenTtl()).toString())
			.header(HttpHeaders.CACHE_CONTROL, "no-store");
	}

	private ResponseCookie refreshCookie(String value, Duration maxAge) {
		return ResponseCookie.from(this.cookieSettings.name(), value)
			.httpOnly(true)
			.secure(this.cookieSettings.secure())
			.sameSite("Strict")
			.path(this.cookieSettings.path())
			.maxAge(maxAge)
			.build();
	}

	private String readRefreshCookie(HttpServletRequest http) {
		Cookie cookie = WebUtils.getCookie(http, this.cookieSettings.name());
		return (cookie != null && !cookie.getValue().isBlank()) ? cookie.getValue() : null;
	}

}
