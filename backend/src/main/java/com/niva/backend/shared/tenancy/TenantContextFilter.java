package com.niva.backend.shared.tenancy;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import com.niva.backend.shared.security.JwtClaims;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.ProblemResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Binds the {@link TenantContext} for the rest of the request from the authenticated JWT.
 * Platform admins get the platform scope. Every other authenticated caller must carry a valid
 * {@code hospital_id} claim, or the request is rejected with 403. Anonymous requests run without
 * a scope.
 * <p>
 * Registered inside the security filter chain (after bearer-token authentication), not as a
 * standalone servlet filter.
 */
public class TenantContextFilter extends OncePerRequestFilter {

	private final ProblemResponses problems;

	public TenantContextFilter(ProblemResponses problems) {
		this.problems = problems;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
			chain.doFilter(request, response);
			return;
		}
		TenantScope scope = scopeOf(jwtAuthentication.getToken());
		if (scope == null) {
			this.problems.write(response, HttpStatus.FORBIDDEN, "Token is not bound to a hospital");
			return;
		}
		try {
			TenantContext.callAs(scope, () -> {
				chain.doFilter(request, response);
				return null;
			});
		}
		catch (IOException | ServletException | RuntimeException ex) {
			throw ex;
		}
		catch (Exception ex) {
			throw new ServletException(ex);
		}
	}

	private static TenantScope scopeOf(Jwt jwt) {
		List<String> roles = jwt.getClaimAsStringList(JwtClaims.ROLES);
		if (roles != null && roles.contains(Role.PLATFORM_ADMIN.name())) {
			return TenantScope.platformWide();
		}
		String hospitalId = jwt.getClaimAsString(JwtClaims.HOSPITAL_ID);
		if (hospitalId == null) {
			return null;
		}
		try {
			return TenantScope.hospital(UUID.fromString(hospitalId));
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
