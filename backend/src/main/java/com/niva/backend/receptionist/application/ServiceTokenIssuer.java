package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.shared.security.JwtClaims;
import com.niva.backend.shared.security.JwtProperties;
import com.niva.backend.shared.security.ServiceTokens;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** Issues short-lived tokens bound to one hospital and one conversation. */
@Component
public class ServiceTokenIssuer {

	static final String AI_RECEPTIONIST = "ai-receptionist";

	private static final String BACKEND = "niva-backend";

	private final JwtEncoder encoder;

	private final JwtProperties jwtProperties;

	private final ReceptionistProperties properties;

	private final Clock clock;

	ServiceTokenIssuer(JwtEncoder encoder, JwtProperties jwtProperties, ReceptionistProperties properties,
			Clock clock) {
		this.encoder = encoder;
		this.jwtProperties = jwtProperties;
		this.properties = properties;
		this.clock = clock;
	}

	/** For the AI service to act through the tool API. */
	public String toolToken(UUID hospitalId, UUID sessionId) {
		return issue(AI_RECEPTIONIST, ServiceTokens.AUDIENCE_TOOLS, ServiceTokens.SCOPE_TOOLS, hospitalId, sessionId,
				this.properties.serviceTokenTtl());
	}

	/** For the backend itself to call the AI service. */
	public String chatToken(UUID hospitalId, UUID sessionId) {
		return issue(BACKEND, ServiceTokens.AUDIENCE_AI, ServiceTokens.SCOPE_CHAT, hospitalId, sessionId,
				this.properties.serviceTokenTtl());
	}

	/** For the backend to ask the voice agent to join this conversation's call. */
	public String voiceToken(UUID hospitalId, UUID sessionId) {
		return issue(BACKEND, ServiceTokens.AUDIENCE_VOICE, ServiceTokens.SCOPE_VOICE_CALL, hospitalId, sessionId,
				this.properties.serviceTokenTtl());
	}

	/**
	 * For the voice agent to speak for the patient during a call. Like the browser's token, but only as long
	 * as the longest call.
	 */
	public String callerToken(UUID hospitalId, UUID sessionId) {
		return issue(sessionId.toString(), ServiceTokens.AUDIENCE_PATIENT, ServiceTokens.SCOPE_PATIENT_CHAT, hospitalId,
				sessionId, this.properties.voice().maxCall().plusMinutes(5));
	}

	/** For a patient's browser. The phone number stays on the server, with the conversation. */
	public String patientToken(UUID hospitalId, UUID sessionId) {
		return issue(sessionId.toString(), ServiceTokens.AUDIENCE_PATIENT, ServiceTokens.SCOPE_PATIENT_CHAT, hospitalId,
				sessionId, this.properties.patientChat().tokenTtl());
	}

	private String issue(String subject, String audience, String scope, UUID hospitalId, UUID sessionId,
			Duration ttl) {
		Instant now = this.clock.instant();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(this.jwtProperties.issuer())
			.audience(List.of(audience))
			.subject(subject)
			.issuedAt(now)
			.expiresAt(now.plus(ttl))
			.id(UUID.randomUUID().toString())
			.claim(ServiceTokens.SCOPE_CLAIM, scope)
			.claim(JwtClaims.HOSPITAL_ID, hospitalId.toString())
			.claim(ServiceTokens.SESSION_ID, sessionId.toString())
			.build();
		return this.encoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
			.getTokenValue();
	}

}
