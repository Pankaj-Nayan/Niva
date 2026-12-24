package com.niva.backend.receptionist;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingSmsSender;
import com.niva.backend.support.StubAiService;
import com.niva.backend.support.StubVoiceAgent;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Calls from the patient's browser: who may start one, and what the voice agent gets to act with. */
@IntegrationTest
class VoiceCallIntegrationTests {

	private static final String CALLS = "/api/v1/patient-chat/calls";

	private static final String SECRET = "test-secret-of-at-least-32-characters";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private StubAiService ai;

	@Autowired
	private StubVoiceAgent agent;

	@Autowired
	private RecordingSmsSender sms;

	private Clinic clinic;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.fixtures
			.call(HttpMethod.PUT, "/api/v1/receptionist/settings", this.clinic.admin(),
					"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		this.ai.answer(200, StubAiService.GREETING);
		this.agent.answer(202, StubVoiceAgent.STARTED);
	}

	@Test
	void aPatientCallsAndTheAgentSpeaksForThemInThisConversationOnly() throws Exception {
		Session patient = verify("KANNADA", true);
		String session = sessionOf(patient);
		this.fixtures.get("/api/v1/patient-chat/conversation", patient).andExpect(jsonPath("$.calls").value(true));

		ResultActions call = this.fixtures.post(CALLS, patient, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.url").value("wss://livekit.niva.test"))
			.andExpect(jsonPath("$.simulatedSpeech").value(true))
			.andExpect(jsonPath("$.maxSeconds").value(900));
		SignedJWT callerToken = SignedJWT.parse(TestFixtures.read(call, "$.token"));
		assertThat(callerToken.verify(new MACVerifier(SECRET.getBytes(StandardCharsets.UTF_8)))).isTrue();
		assertThat(callerToken.getJWTClaimsSet().getSubject()).isEqualTo("patient");
		assertThat(callerToken.getJWTClaimsSet().getJSONObjectClaim("video")).containsEntry("room", "call-" + session);

		StubAiService.Received started = this.agent.received().getFirst();
		JWTClaimsSet service = SignedJWT.parse(started.authorization().substring("Bearer ".length())).getJWTClaimsSet();
		assertThat(service.getAudience()).containsExactly("niva-voice");
		assertThat(service.getStringClaim("scope")).isEqualTo("voice-call");
		assertThat(service.getStringClaim("session_id")).isEqualTo(session);
		Map<String, Object> body = JsonPath.read(started.body(), "$");
		assertThat(body).containsEntry("room", "call-" + session)
			.containsEntry("livekitUrl", "ws://livekit:7880")
			.containsEntry("language", "kn")
			.containsEntry("maxSeconds", 900);
		JWTClaimsSet agentRoom = SignedJWT.parse((String) body.get("agentToken")).getJWTClaimsSet();
		assertThat(agentRoom.getSubject()).isEqualTo("niva-voice");
		assertThat(agentRoom.getJSONObjectClaim("video")).containsEntry("room", "call-" + session);

		// What the agent heard goes into the same conversation, as if typed.
		Session caller = new Session((String) body.get("patientToken"), null);
		assertThat(sessionOf(caller)).isEqualTo(session);
		this.fixtures.post("/api/v1/patient-chat/messages", caller, "{\"message\":\"Namaskara\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reply").value("Hello!"));
		this.fixtures.get("/api/v1/patient-chat/conversation", patient)
			.andExpect(jsonPath("$.messages[0].content").value("Namaskara"));
		// The token that starts calls is good for nothing else.
		Session voiceService = new Session(started.authorization().substring("Bearer ".length()), null);
		this.fixtures.post("/api/v1/patient-chat/messages", voiceService, "{\"message\":\"hi\"}")
			.andExpect(status().isUnauthorized());
		this.fixtures.get("/api/v1/receptionist/sessions", voiceService).andExpect(status().isUnauthorized());
	}

	@Test
	void onlyAnAgreedOpenConversationCanCallAndStaffCannot() throws Exception {
		Session undecided = verify("ENGLISH", false);
		this.fixtures.post(CALLS, undecided, null).andExpect(status().isConflict());
		this.fixtures.post(CALLS, this.clinic.receptionist(), null).andExpect(status().isUnauthorized());
		this.fixtures.post(CALLS, null, null).andExpect(status().isUnauthorized());

		Session patient = verify("ENGLISH", true);
		this.ai.answer(200, """
				{"reply":"112","intent":"EMERGENCY","awaitingConfirmation":false,"handoff":true,
				"handoffReason":"Possible emergency"}""");
		this.fixtures.post("/api/v1/patient-chat/messages", patient, "{\"message\":\"help\"}")
			.andExpect(jsonPath("$.status").value("HANDOFF"));
		this.fixtures.post(CALLS, patient, null).andExpect(status().isConflict());
		assertThat(this.agent.received()).isEmpty();
	}

	@Test
	void busyLinesAndRunningCallsAreReported() throws Exception {
		Session patient = verify("HINDI", true);
		this.agent.answer(409, "{}");
		this.fixtures.post(CALLS, patient, null)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("This conversation is already in a call"));
		this.agent.answer(503, "{\"detail\":\"All lines are busy\"}");
		this.fixtures.post(CALLS, patient, null).andExpect(status().isServiceUnavailable());
		this.agent.answer(202, "not json");
		this.fixtures.post(CALLS, patient, null).andExpect(status().isServiceUnavailable());
	}

	@Test
	void aConversationCanStartFewCalls() throws Exception {
		Session patient = verify("ENGLISH", true);
		for (int i = 0; i < 6; i++) {
			this.fixtures.post(CALLS, patient, null).andExpect(status().isOk());
		}
		this.fixtures.post(CALLS, patient, null).andExpect(status().isTooManyRequests());
	}

	@Test
	void anotherHospitalsPatientCannotJoinThisRoom() throws Exception {
		Session here = verify("ENGLISH", true);
		Clinic other = this.fixtures.clinic();
		this.fixtures
			.call(HttpMethod.PUT, "/api/v1/receptionist/settings", other.admin(),
					"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		Session there = verify(other, "ENGLISH", true);
		String hereRoom = JsonPath.read(this.fixtures.post(CALLS, here, null).andReturn().getResponse().getContentAsString(),
				"$.token");
		String thereRoom = JsonPath.read(
				this.fixtures.post(CALLS, there, null).andReturn().getResponse().getContentAsString(), "$.token");
		assertThat(SignedJWT.parse(hereRoom).getJWTClaimsSet().getJSONObjectClaim("video").get("room"))
			.isNotEqualTo(SignedJWT.parse(thereRoom).getJWTClaimsSet().getJSONObjectClaim("video").get("room"));
	}

	private Session verify(String language, boolean agree) throws Exception {
		return verify(this.clinic, language, agree);
	}

	private Session verify(Clinic at, String language, boolean agree) throws Exception {
		String phone = "+9191%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
		this.fixtures.forgetCooldown(phone);
		String path = "/api/v1/public/hospitals/" + at.hospital().getCode() + "/verifications";
		String ip = "10.%d.%d.%d".formatted(ThreadLocalRandom.current().nextInt(256),
				ThreadLocalRandom.current().nextInt(256), ThreadLocalRandom.current().nextInt(256));
		String id = TestFixtures.read(this.mvc
			.perform(post(path).with(request -> {
				request.setRemoteAddr(ip);
				return request;
			}).contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"%s\",\"language\":\"%s\"}".formatted(phone, language)))
			.andExpect(status().isAccepted()), "$.id");
		String token = TestFixtures.read(this.mvc.perform(post(path + "/" + id + "/confirm").with(request -> {
			request.setRemoteAddr(ip);
			return request;
		}).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + this.sms.codeSentTo(phone) + "\"}"))
			.andExpect(status().isOk()), "$.token");
		Session patient = new Session(token, null);
		if (agree) {
			this.fixtures.post("/api/v1/patient-chat/consent", patient, "{\"noticeVersion\":\"2026-12\"}")
				.andExpect(status().isNoContent());
		}
		return patient;
	}

	private static String sessionOf(Session patient) throws Exception {
		return SignedJWT.parse(patient.accessToken()).getJWTClaimsSet().getStringClaim("session_id");
	}

}
