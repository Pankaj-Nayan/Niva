package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.springframework.stereotype.Component;

/**
 * Access tokens for LiveKit rooms (https://docs.livekit.io/frontends/reference/tokens-grants/): HS256, signed
 * with the API secret, the API key as issuer. Each token lets one participant into one room, with the
 * microphone and data only. LiveKit can't revoke a token, so they are short.
 */
@Component
class LiveKitTokens {

	static final String CALLER = "patient";

	static final String AGENT = "niva-voice";

	private final ReceptionistProperties properties;

	private final Clock clock;

	LiveKitTokens(ReceptionistProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
	}

	static String room(UUID sessionId) {
		return "call-" + sessionId;
	}

	/** To join within a few minutes; the connection then stays up as long as the call. */
	String forCaller(UUID sessionId) {
		return sign(CALLER, room(sessionId), Duration.ofMinutes(5));
	}

	String forAgent(UUID sessionId) {
		return sign(AGENT, room(sessionId), this.properties.voice().maxCall().plusMinutes(5));
	}

	private String sign(String identity, String room, Duration ttl) {
		ReceptionistProperties.Voice voice = this.properties.voice();
		Instant now = this.clock.instant();
		Map<String, Object> grant = Map.of("room", room, "roomJoin", true, "canPublish", true, "canSubscribe", true,
				"canPublishData", true, "canPublishSources", List.of("microphone"), "canUpdateOwnMetadata", false);
		JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(voice.apiKey())
			.subject(identity)
			.notBeforeTime(Date.from(now.minusSeconds(10)))
			.expirationTime(Date.from(now.plus(ttl)))
			.jwtID(UUID.randomUUID().toString())
			.claim("video", grant)
			.build();
		try {
			SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
			jwt.sign(new MACSigner(voice.apiSecret().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
			return jwt.serialize();
		}
		catch (JOSEException ex) {
			// Without the message: it can describe the secret.
			throw new IllegalStateException("The LiveKit secret can't sign tokens; it needs 32 characters or more");
		}
	}

}
