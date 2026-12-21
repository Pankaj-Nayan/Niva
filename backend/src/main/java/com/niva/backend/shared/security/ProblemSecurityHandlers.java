package com.niva.backend.shared.security;

import java.io.IOException;

import com.niva.backend.shared.web.ProblemResponses;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * 401/403 responses from the security filter chain. The bearer-token delegates set the status
 * and the RFC 6750 {@code WWW-Authenticate} header; the body is a problem detail.
 */
final class ProblemSecurityHandlers {

	private ProblemSecurityHandlers() {
	}

	static AuthenticationEntryPoint authenticationEntryPoint(ProblemResponses problems) {
		BearerTokenAuthenticationEntryPoint delegate = new BearerTokenAuthenticationEntryPoint();
		return (HttpServletRequest request, HttpServletResponse response, AuthenticationException ex) -> {
			delegate.commence(request, response, ex);
			writeBody(problems, response, HttpStatus.UNAUTHORIZED, "Authentication is required");
		};
	}

	static AccessDeniedHandler accessDeniedHandler(ProblemResponses problems) {
		BearerTokenAccessDeniedHandler delegate = new BearerTokenAccessDeniedHandler();
		return (HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex) -> {
			delegate.handle(request, response, ex);
			writeBody(problems, response, HttpStatus.FORBIDDEN, "Access is denied");
		};
	}

	private static void writeBody(ProblemResponses problems, HttpServletResponse response, HttpStatus status,
			String detail) throws IOException {
		problems.write(response, status, detail);
	}

}
