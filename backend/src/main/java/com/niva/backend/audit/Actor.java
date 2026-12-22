package com.niva.backend.audit;

import java.util.List;
import java.util.UUID;

import com.niva.backend.shared.security.ServiceTokens;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** @param id the account of staff, the conversation of a patient or the AI receptionist, otherwise null */
record Actor(Type type, UUID id) {

	static Actor current() {
		if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken authentication)) {
			return new Actor(Type.SYSTEM, null);
		}
		Jwt token = authentication.getToken();
		List<String> audience = token.getAudience();
		if (audience.contains(ServiceTokens.AUDIENCE_PATIENT)) {
			return new Actor(Type.PATIENT, conversation(token));
		}
		if (audience.contains(ServiceTokens.AUDIENCE_TOOLS)) {
			return new Actor(Type.AI_RECEPTIONIST, conversation(token));
		}
		return new Actor(Type.STAFF, UUID.fromString(token.getSubject()));
	}

	private static UUID conversation(Jwt token) {
		return UUID.fromString(token.getClaimAsString(ServiceTokens.SESSION_ID));
	}

	enum Type {

		STAFF, PATIENT, AI_RECEPTIONIST,

		/** Scheduled jobs and demo data. */
		SYSTEM

	}

}
