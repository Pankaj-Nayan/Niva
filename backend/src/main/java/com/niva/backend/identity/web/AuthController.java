package com.niva.backend.identity.web;

import java.time.Duration;

import com.niva.backend.identity.application.AuthService;
import com.niva.backend.identity.application.AuthService.AuthResult;
import com.niva.backend.identity.application.IdentityExceptions.InvalidRefreshTokenException;
import com.niva.backend.identity.application.IdentityProperties;
import com.niva.backend.identity.web.AuthDtos.AuthResponse;
import com.niva.backend.identity.web.AuthDtos.LoginRequest;
import com.niva.backend.identity.web.AuthDtos.RegisterRequest;
import com.niva.backend.identity.web.AuthDtos.UserResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

/**
 * Access token goes in the JSON body (the client keeps it in memory); the refresh token only
 * ever travels in an HttpOnly, SameSite=Strict cookie scoped to {@code /api/v1/auth}.
 */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

	private final AuthService authService;

	private final IdentityProperties properties;

	private final IdentityProperties.RefreshCookie cookieSettings;

	AuthController(AuthService authService, IdentityProperties properties) {
		this.authService = authService;
		this.properties = properties;
		this.cookieSettings = properties.refreshCookie();
	}

	@PostMapping("/register")
	ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
		AuthResult result = this.authService.register(request.email(), request.password(), request.displayName());
		return respond(HttpStatus.CREATED, result);
	}

	@PostMapping("/login")
	ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
		AuthResult result = this.authService.login(request.email(), request.password(), http.getRemoteAddr());
		return respond(HttpStatus.OK, result);
	}

	@PostMapping("/refresh")
	ResponseEntity<AuthResponse> refresh(HttpServletRequest http) {
		String rawToken = readRefreshCookie(http);
		if (rawToken == null) {
			throw new InvalidRefreshTokenException();
		}
		return respond(HttpStatus.OK, this.authService.refresh(rawToken));
	}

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

	private ResponseEntity<AuthResponse> respond(HttpStatus status, AuthResult result) {
		AuthResponse body = new AuthResponse(result.accessToken(), "Bearer",
				this.properties.accessTokenTtl().toSeconds(), UserResponse.from(result.user()));
		return ResponseEntity.status(status)
			.header(HttpHeaders.SET_COOKIE,
					refreshCookie(result.refreshToken(), this.properties.refreshTokenTtl()).toString())
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(body);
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
