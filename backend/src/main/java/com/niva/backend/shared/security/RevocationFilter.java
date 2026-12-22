package com.niva.backend.shared.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects verified tokens that were revoked, with the same 401 as an expired one, so clients react
 * the same way: they refresh, and that fails too. Registered inside the security filter chain for users.
 */
class RevocationFilter extends OncePerRequestFilter {

	private final AccessRevocation revocation;

	private final AuthenticationEntryPoint entryPoint;

	RevocationFilter(AccessRevocation revocation, AuthenticationEntryPoint entryPoint) {
		this.revocation = revocation;
		this.entryPoint = entryPoint;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken authentication
				&& !this.revocation.allows(authentication.getToken())) {
			SecurityContextHolder.clearContext();
			this.entryPoint.commence(request, response, new InvalidBearerTokenException("The token was revoked"));
			return;
		}
		chain.doFilter(request, response);
	}

}
