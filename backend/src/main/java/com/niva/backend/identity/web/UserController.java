package com.niva.backend.identity.web;

import java.util.UUID;

import com.niva.backend.identity.application.UserAccountService;
import com.niva.backend.identity.web.AuthDtos.UserResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
class UserController {

	private final UserAccountService accounts;

	UserController(UserAccountService accounts) {
		this.accounts = accounts;
	}

	@Operation(summary = "Get the authenticated user's profile")
	@GetMapping("/me")
	UserResponse me(@AuthenticationPrincipal Jwt jwt) {
		return UserResponse.from(this.accounts.getById(UUID.fromString(jwt.getSubject())));
	}

}
