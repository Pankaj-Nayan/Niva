package com.niva.backend.receptionist;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.StubAiService;
import com.niva.backend.support.StubAiService.Received;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class ReceptionistChatIntegrationTests {

	private static final String SESSIONS = "/api/v1/receptionist/sessions";

	private static final String SETTINGS = "/api/v1/receptionist/settings";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private StubAiService ai;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.ai.answer(200, StubAiService.GREETING);
	}

	@Test
	void chatPassesScopedTokensAndKeepsATranscript() throws Exception {
		String id = start(this.clinic.receptionist(), "{\"language\":\"HINDI\",\"callerAgreed\":true}");
		send(id, "Namaste").andExpect(status().isOk())
			.andExpect(jsonPath("$.reply").value("Hello!"))
			.andExpect(jsonPath("$.status").value("ACTIVE"));

		Received request = this.ai.received().getFirst();
		assertThat(request.correlationId()).hasSize(36);
		assertThat(JsonPath.<String>read(request.body(), "$.language")).isEqualTo("hi");
		SignedJWT chatToken = SignedJWT.parse(request.authorization().substring("Bearer ".length()));
		SignedJWT toolToken = SignedJWT.parse(JsonPath.<String>read(request.body(), "$.toolToken"));
		assertThat(chatToken.getHeader().getKeyID()).isNotBlank();
		assertThat(chatToken.getJWTClaimsSet().getAudience()).containsExactly("niva-ai");
		assertThat(toolToken.getJWTClaimsSet().getAudience()).containsExactly("niva-ai-tools");
		for (SignedJWT token : new SignedJWT[] { chatToken, toolToken }) {
			assertThat(token.getJWTClaimsSet().getStringClaim("hospital_id"))
				.isEqualTo(this.clinic.hospital().getId().toString());
			assertThat(token.getJWTClaimsSet().getStringClaim("session_id")).isEqualTo(id);
		}

		this.fixtures.get(SESSIONS + "/" + id, this.clinic.admin())
			.andExpect(jsonPath("$.session.messageCount").value(2))
			.andExpect(jsonPath("$.messages[0].author").value("CALLER"))
			.andExpect(jsonPath("$.messages[0].content").value("Namaste"))
			.andExpect(jsonPath("$.messages[1].author").value("ASSISTANT"));
	}

	@Test
	void handoffStopsTheChatUntilStaffDealtWithIt() throws Exception {
		String id = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		this.ai.answer(200, """
				{"reply":"Call 112","intent":"EMERGENCY","awaitingConfirmation":false,"handoff":true,
				"handoffReason":"Possible emergency"}""");
		send(id, "chest pain").andExpect(jsonPath("$.status").value("HANDOFF"));
		send(id, "hello?").andExpect(status().isConflict());

		this.fixtures.get(SESSIONS + "?status=HANDOFF", this.clinic.receptionist())
			.andExpect(jsonPath("$.items[0].id").value(id))
			.andExpect(jsonPath("$.items[0].handoffReason").value("Possible emergency"));
		this.fixtures.post(SESSIONS + "/" + id + "/end", this.clinic.receptionist(), "{}")
			.andExpect(jsonPath("$.status").value("ENDED"));
	}

	@Test
	void completedActionIsReported() throws Exception {
		UUID appointmentId = UUID.randomUUID();
		String id = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		this.ai.answer(200, """
				{"reply":"Booked","intent":"BOOK","awaitingConfirmation":false,"handoff":false,
				"action":{"type":"BOOK","appointmentId":"%s"}}""".formatted(appointmentId));
		send(id, "yes").andExpect(jsonPath("$.changedAppointmentId").value(appointmentId.toString()));
	}

	@Test
	void failuresOfTheAiServiceAreTranslatedAndLeaveNoTrace() throws Exception {
		String id = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		this.ai.answer(503, "{\"detail\":\"internal detail\"}");
		send(id, "hi").andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.detail").value("The AI receptionist is not available right now. Try again."));
		this.ai.answer(200, "not json");
		send(id, "hi").andExpect(status().isServiceUnavailable());
		this.ai.answer(409, "{}");
		send(id, "hi").andExpect(status().isConflict());
		this.fixtures.get(SESSIONS + "/" + id, this.clinic.admin()).andExpect(jsonPath("$.messages").isEmpty());
	}

	@Test
	void idleConversationCannotBeContinued() throws Exception {
		String id = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		this.jdbc.update("update receptionist_sessions set last_activity_at = utc_timestamp() - interval 31 minute "
				+ "where id = uuid_to_bin(?)", id);
		send(id, "hi").andExpect(status().isConflict());
		assertThat(this.ai.received()).isEmpty();
		this.fixtures.get(SESSIONS + "/" + id, this.clinic.admin())
			.andExpect(jsonPath("$.session.status").value("ENDED"));
	}

	@Test
	void hospitalsAndRolesAreSeparated() throws Exception {
		String id = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		send(id, "private").andExpect(status().isOk());
		Clinic other = this.fixtures.clinic();

		this.fixtures.get(SESSIONS + "/" + id, other.admin()).andExpect(status().isNotFound());
		this.fixtures.post(SESSIONS + "/" + id + "/messages", other.receptionist(), "{\"message\":\"hi\"}")
			.andExpect(status().isNotFound());
		this.fixtures.post(SESSIONS + "/" + id + "/end", other.receptionist(), "{}").andExpect(status().isNotFound());
		this.fixtures.get(SESSIONS, other.admin()).andExpect(jsonPath("$.totalItems").value(0));

		saveSettings(this.clinic.admin(), false, 7).andExpect(status().isOk());
		this.fixtures.get(SETTINGS, other.admin()).andExpect(jsonPath("$.enabled").value(true));
		saveSettings(this.clinic.receptionist(), true, 7).andExpect(status().isForbidden());
		for (Session user : new Session[] { this.clinic.doctor(),
				this.fixtures.login(this.fixtures.platformAdmin()) }) {
			this.fixtures.get(SESSIONS, user).andExpect(status().isForbidden());
		}
	}

	@Test
	void settingsControlAvailabilityAndRetention() throws Exception {
		this.fixtures.get(SETTINGS, this.clinic.receptionist())
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(jsonPath("$.transcriptRetentionDays").value(30));
		saveSettings(this.clinic.admin(), true, 400).andExpect(status().isBadRequest());

		String recent = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		send(recent, "hi").andExpect(status().isOk());
		String old = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		send(old, "hi").andExpect(status().isOk());
		this.jdbc.update("update receptionist_messages set created_at = utc_timestamp() - interval 8 day "
				+ "where session_id = uuid_to_bin(?)", old);
		this.chat.purgeExpiredTranscripts();
		assertThat(messagesOf(old)).isEqualTo(2);
		saveSettings(this.clinic.admin(), true, 7).andExpect(status().isOk());
		this.chat.purgeExpiredTranscripts();
		assertThat(messagesOf(old)).isZero();
		assertThat(messagesOf(recent)).isEqualTo(2);

		saveSettings(this.clinic.admin(), true, 0).andExpect(status().isOk());
		String unrecorded = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		send(unrecorded, "hi").andExpect(status().isOk());
		assertThat(messagesOf(unrecorded)).isZero();

		saveSettings(this.clinic.admin(), false, 7).andExpect(status().isOk());
		send(recent, "hi").andExpect(status().isConflict());
		this.fixtures.post(SESSIONS, this.clinic.receptionist(), "{\"callerAgreed\":true}").andExpect(status().isConflict());
	}

	@Test
	void staffConfirmThatTheCallerAgreedToTheAi() throws Exception {
		for (String body : new String[] { "{}", "{\"callerAgreed\":false}" }) {
			this.fixtures.post(SESSIONS, this.clinic.receptionist(), body).andExpect(status().isBadRequest());
		}
		String id = start(this.clinic.receptionist(), "{\"callerAgreed\":true}");
		this.fixtures.get(SESSIONS + "/" + id, this.clinic.admin())
			.andExpect(jsonPath("$.consent.agreedAt").isNotEmpty())
			.andExpect(jsonPath("$.consent.noticeVersion").value("2026-12"))
			.andExpect(jsonPath("$.consent.recordedBy").isNotEmpty());
	}

	private String start(Session user, String body) throws Exception {
		return TestFixtures.read(this.fixtures.post(SESSIONS, user, body).andExpect(status().isCreated()), "$.id");
	}

	private ResultActions send(String id, String message) throws Exception {
		return this.fixtures.post(SESSIONS + "/" + id + "/messages", this.clinic.receptionist(),
				"{\"message\":\"" + message + "\"}");
	}

	private ResultActions saveSettings(Session user, boolean enabled, int days) throws Exception {
		return this.mvc.perform(put(SETTINGS).header("Authorization", user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\":%s,\"widgetEnabled\":false,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":%d}".formatted(enabled,
					days)));
	}

	private int messagesOf(String sessionId) {
		return this.jdbc.queryForObject("select count(*) from receptionist_messages where session_id = uuid_to_bin(?)",
				Integer.class, sessionId);
	}

}
