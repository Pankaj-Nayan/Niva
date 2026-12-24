package com.niva.backend.receptionist.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class LiveKitTokensTests {

	private static final String SECRET = "a-secret-of-at-least-thirty-two-chars";

	private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

	private static final UUID SESSION = UUID.fromString("6f1c2c64-9d8e-4b0e-9a55-5c8e2f1d7a10");

	@Test
	void letsTheCallerIntoTheConversationsRoomWithTheMicrophoneOnly() throws Exception {
		SignedJWT token = SignedJWT.parse(tokens(SECRET).forCaller(SESSION));
		assertThat(token.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
		assertThat(token.verify(new MACVerifier(SECRET.getBytes(StandardCharsets.UTF_8)))).isTrue();
		JWTClaimsSet claims = token.getJWTClaimsSet();
		assertThat(claims.getIssuer()).isEqualTo("key");
		assertThat(claims.getSubject()).isEqualTo("patient");
		assertThat(claims.getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
		Map<String, Object> video = claims.getJSONObjectClaim("video");
		assertThat(video).containsEntry("room", "call-" + SESSION)
			.containsEntry("roomJoin", true)
			.containsEntry("canUpdateOwnMetadata", false)
			.doesNotContainKeys("roomAdmin", "roomCreate", "roomList", "roomRecord");
		assertThat(video.get("canPublishSources")).asList().containsExactly("microphone");
	}

	@Test
	void theAgentStaysAsLongAsTheLongestCall() throws Exception {
		JWTClaimsSet claims = SignedJWT.parse(tokens(SECRET).forAgent(SESSION)).getJWTClaimsSet();
		assertThat(claims.getSubject()).isEqualTo("niva-voice");
		assertThat(claims.getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(20)));
	}

	@Test
	void aShortSecretIsRefusedWithoutBeingNamed() {
		assertThatIllegalStateException().isThrownBy(() -> tokens("too-short").forCaller(SESSION))
			.withMessageNotContaining("too-short");
	}

	private static LiveKitTokens tokens(String secret) {
		Map<String, String> settings = Map.of("niva.receptionist.voice.livekit-url", "wss://livekit.test",
				"niva.receptionist.voice.api-key", "key", "niva.receptionist.voice.api-secret", secret);
		ReceptionistProperties properties = new Binder(new MapConfigurationPropertySource(settings))
			.bindOrCreate("niva.receptionist", ReceptionistProperties.class);
		return new LiveKitTokens(properties, Clock.fixed(NOW, ZoneOffset.UTC));
	}

}
