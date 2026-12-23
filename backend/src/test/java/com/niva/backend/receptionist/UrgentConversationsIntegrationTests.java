package com.niva.backend.receptionist;

import java.util.UUID;

import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.StubAiService;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class UrgentConversationsIntegrationTests {

	private static final String SESSIONS = "/api/v1/receptionist/sessions";

	private static final String URGENT = "/api/v1/receptionist/urgent";

	private static final String HIGH = """
			{"reply":"Call 112","intent":"EMERGENCY","awaitingConfirmation":false,"handoff":true,
			"handoffReason":"Possible emergency","urgency":"HIGH","urgencySigns":["chest pain"],
			"urgencySummary":"Urgency HIGH: chest pain. Language: English. The caller wrote: my chest hurts"}""";

	private static final String MEDIUM = """
			{"reply":"Which doctor?","intent":"BOOK","awaitingConfirmation":false,"handoff":false,
			"urgency":"MEDIUM","urgencySigns":["fever"],
			"urgencySummary":"Urgency MEDIUM: fever. Language: English. The caller wrote: very high fever"}""";

	private static final String CALM = """
			{"reply":"Fine","intent":"BOOK","awaitingConfirmation":false,"handoff":false,"urgency":"NONE",
			"urgencySigns":[]}""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private StubAiService ai;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private Session nurse;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.nurse = this.fixtures.sessionOf(Role.NURSE, this.clinic.hospital().getId());
	}

	@Test
	void anEmergencyAlertsStaffAtOnceWithoutPersonalData() throws Exception {
		MvcResult stream = openStream(this.nurse);
		String id = start();
		this.ai.answer(200, HIGH);
		send(id, "my chest hurts").andExpect(jsonPath("$.status").value("HANDOFF"))
			.andExpect(jsonPath("$.urgency").value("HIGH"));

		String events = stream.getResponse().getContentAsString();
		assertThat(events).contains("event:ready").contains("event:urgent").contains(id).contains("\"HIGH\"");
		assertThat(events).doesNotContain("chest");

		this.fixtures.get(URGENT, this.nurse)
			.andExpect(jsonPath("$[0].id").value(id))
			.andExpect(jsonPath("$[0].urgency").value("HIGH"))
			.andExpect(jsonPath("$[0].urgencySigns[0]").value("chest pain"))
			.andExpect(jsonPath("$[0].urgencyRaisedAt").isNotEmpty());
		this.fixtures.get(URGENT + "/" + id, this.nurse)
			.andExpect(jsonPath("$.urgencySummary").value(
					"Urgency HIGH: chest pain. Language: English. The caller wrote: my chest hurts"))
			.andExpect(jsonPath("$.messages[0].content").value("my chest hurts"));
		String stored = this.jdbc.queryForObject(
				"select urgency_summary from receptionist_sessions where id = uuid_to_bin(?)", String.class, id);
		assertThat(stored).doesNotContain("chest");
	}

	@Test
	void urgencyOnlyRisesAndTheMostUrgentComeFirst() throws Exception {
		String medium = start();
		this.ai.answer(200, MEDIUM);
		send(medium, "very high fever").andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.urgency").value("MEDIUM"));
		this.ai.answer(200, CALM);
		send(medium, "better now").andExpect(jsonPath("$.urgency").value("MEDIUM"));
		String high = start();
		this.ai.answer(200, HIGH);
		send(high, "my chest hurts");
		start(); // not urgent

		this.fixtures.get(URGENT, this.nurse)
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].id").value(high))
			.andExpect(jsonPath("$[1].id").value(medium))
			.andExpect(jsonPath("$[1].urgencySigns[0]").value("fever"));
		this.fixtures.get(URGENT + "/" + medium, this.nurse)
			.andExpect(jsonPath("$.urgencySummary").value(
					"Urgency MEDIUM: fever. Language: English. The caller wrote: very high fever"));
	}

	@Test
	void oneMemberOfStaffTakesOverAndTheAssistantStops() throws Exception {
		String id = start();
		this.ai.answer(200, MEDIUM);
		send(id, "very high fever");
		MvcResult stream = openStream(this.clinic.receptionist());

		this.fixtures.post(URGENT + "/" + id + "/take-over", this.nurse, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("HANDOFF"))
			.andExpect(jsonPath("$.takenOverBy").isNotEmpty())
			.andExpect(jsonPath("$.takenOverAt").isNotEmpty());
		assertThat(stream.getResponse().getContentAsString()).contains(id).contains("\"HANDOFF\"");
		this.fixtures.post(URGENT + "/" + id + "/take-over", this.nurse, null).andExpect(status().isOk());
		this.fixtures.post(URGENT + "/" + id + "/take-over", this.clinic.receptionist(), null)
			.andExpect(status().isConflict());
		send(id, "hello?").andExpect(status().isConflict());

		this.fixtures.post(URGENT + "/" + id + "/end", this.nurse, null).andExpect(jsonPath("$.status").value("ENDED"));
		this.fixtures.get(URGENT, this.nurse).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.post(URGENT + "/" + id + "/take-over", this.nurse, null).andExpect(status().isConflict());
	}

	@Test
	void hospitalsAndRolesAreSeparated() throws Exception {
		Clinic other = this.fixtures.clinic();
		Session otherNurse = this.fixtures.sessionOf(Role.NURSE, other.hospital().getId());
		MvcResult otherStream = openStream(otherNurse);
		String id = start();
		this.ai.answer(200, HIGH);
		send(id, "my chest hurts");

		assertThat(otherStream.getResponse().getContentAsString()).doesNotContain(id);
		this.fixtures.get(URGENT, otherNurse).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(URGENT + "/" + id, otherNurse).andExpect(status().isNotFound());
		this.fixtures.post(URGENT + "/" + id + "/take-over", other.receptionist(), null)
			.andExpect(status().isNotFound());
		this.fixtures.post(URGENT + "/" + id + "/end", other.admin(), null).andExpect(status().isNotFound());

		this.fixtures.get(URGENT, this.clinic.admin()).andExpect(status().isOk());
		for (Session user : new Session[] { this.clinic.doctor(),
				this.fixtures.login(this.fixtures.platformAdmin()) }) {
			this.fixtures.get(URGENT, user).andExpect(status().isForbidden());
			this.fixtures.get(URGENT + "/stream", user).andExpect(status().isForbidden());
		}
		this.fixtures.get(URGENT + "/stream", null).andExpect(status().isUnauthorized());
		// A nurse sees urgent conversations only, not all of them, nor patients and appointments.
		this.fixtures.get(SESSIONS, this.nurse).andExpect(status().isForbidden());
		this.fixtures.get("/api/v1/patients/" + UUID.randomUUID(), this.nurse).andExpect(status().isForbidden());
	}

	@Test
	void hospitalAdminsCanInviteNurses() throws Exception {
		this.fixtures.post("/api/v1/invites", this.clinic.admin(), """
				{"email":"%s","role":"NURSE"}""".formatted(TestFixtures.uniqueEmail()))
			.andExpect(status().isCreated());
	}

	private MvcResult openStream(Session user) throws Exception {
		return this.mvc.perform(get(URGENT + "/stream").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(request().asyncStarted())
			.andReturn();
	}

	private String start() throws Exception {
		this.ai.answer(200, StubAiService.GREETING);
		return TestFixtures.read(this.fixtures.post(SESSIONS, this.clinic.receptionist(), "{\"callerAgreed\":true}")
			.andExpect(status().isCreated()), "$.id");
	}

	private ResultActions send(String id, String text) throws Exception {
		return this.fixtures.post(SESSIONS + "/" + id + "/messages", this.clinic.receptionist(),
				"{\"message\":\"%s\"}".formatted(text));
	}

}
