package com.niva.backend.receptionist;

import java.util.List;
import java.util.UUID;

import com.niva.backend.identity.domain.User;
import com.niva.backend.receptionist.application.CareQueue;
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
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class CareQueueIntegrationTests {

	private static final String SESSIONS = "/api/v1/receptionist/sessions";

	private static final String CASES = "/api/v1/care/cases";

	private static final String HIGH = """
			{"reply":"Call 112","intent":"EMERGENCY","awaitingConfirmation":false,"handoff":true,
			"handoffReason":"Possible emergency","urgency":"HIGH","urgencySigns":["chest pain"],
			"urgencySummary":"Urgency HIGH: chest pain."}""";

	private static final String MEDIUM = """
			{"reply":"Which doctor?","intent":"BOOK","awaitingConfirmation":false,"handoff":false,
			"urgency":"MEDIUM","urgencySigns":["fever"],"urgencySummary":"Urgency MEDIUM: fever."}""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private StubAiService ai;

	@Autowired
	private CareQueue queue;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private User nurseUser;

	private Session nurse;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.nurseUser = this.fixtures.user(Role.NURSE, this.clinic.hospital().getId());
		this.nurse = this.fixtures.login(this.nurseUser);
	}

	@Test
	void anEmergencyBecomesACaseThatOnlyStaffMoveOnAndClear() throws Exception {
		String sessionId = conversation(HIGH);
		String caseId = TestFixtures.read(this.fixtures.get(CASES, this.nurse)
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].sessionId").value(sessionId))
			.andExpect(jsonPath("$[0].state").value("OPEN"))
			.andExpect(jsonPath("$[0].urgency").value("HIGH"))
			.andExpect(jsonPath("$[0].signs[0]").value("chest pain")), "$[0].id");

		// Nobody took it in time.
		MvcResult stream = this.mvc
			.perform(get("/api/v1/receptionist/urgent/stream").header(HttpHeaders.AUTHORIZATION, this.nurse.bearer()))
			.andExpect(request().asyncStarted())
			.andReturn();
		this.jdbc.update("update care_cases set due_at = utc_timestamp() - interval 1 second where id = uuid_to_bin(?)",
				caseId);
		this.queue.escalateOverdue();
		assertThat(stream.getResponse().getContentAsString()).contains("event:case").contains(caseId)
			.contains("ESCALATED");

		this.fixtures.post(CASES + "/" + caseId + "/take", this.nurse, null)
			.andExpect(jsonPath("$.state").value("TAKEN"))
			.andExpect(jsonPath("$.assignedTo").value(this.nurseUser.getId().toString()))
			.andExpect(jsonPath("$.assignedToName").value(this.nurseUser.getDisplayName()));
		this.fixtures.get("/api/v1/receptionist/urgent/" + sessionId, this.nurse)
			.andExpect(jsonPath("$.session.status").value("HANDOFF"))
			.andExpect(jsonPath("$.session.takenOverBy").value(this.nurseUser.getId().toString()));
		this.fixtures.post(CASES + "/" + caseId + "/take", this.clinic.receptionist(), null)
			.andExpect(status().isConflict());

		// Only the one who has it hands it on, and only to somebody who can take cases.
		User receptionist = this.fixtures.user(Role.RECEPTIONIST, this.clinic.hospital().getId());
		handOver(caseId, this.clinic.receptionist(), receptionist.getId()).andExpect(status().isConflict());
		User doctor = this.fixtures.user(Role.DOCTOR, this.clinic.hospital().getId());
		handOver(caseId, this.nurse, doctor.getId()).andExpect(status().isBadRequest());
		handOver(caseId, this.nurse, receptionist.getId()).andExpect(jsonPath("$.assignedTo")
			.value(receptionist.getId().toString()));

		Session colleague = this.fixtures.login(receptionist);
		this.fixtures.post(CASES + "/" + caseId + "/resolve", colleague, """
				{"outcome":"SENT_TO_EMERGENCY","note":"Son drives him to the emergency department"}""")
			.andExpect(jsonPath("$.state").value("RESOLVED"))
			.andExpect(jsonPath("$.resolvedByName").value(receptionist.getDisplayName()));
		this.fixtures.post(CASES + "/" + caseId + "/resolve", this.nurse, "{\"outcome\":\"OTHER\"}")
			.andExpect(status().isConflict());

		this.fixtures.get(CASES, this.nurse).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(CASES + "/resolved", this.nurse)
			.andExpect(jsonPath("$.items[0].id").value(caseId))
			.andExpect(jsonPath("$.items[0].outcome").value("SENT_TO_EMERGENCY"));
		this.fixtures.get(CASES + "/" + caseId, this.nurse)
			.andExpect(jsonPath("$.history[*].type").value(contains("OPENED", "ESCALATED", "TAKEN", "HANDED_OVER",
					"RESOLVED")))
			.andExpect(jsonPath("$.history[0].actorId").doesNotExist())
			.andExpect(jsonPath("$.history[3].actorName").value(this.nurseUser.getDisplayName()))
			.andExpect(jsonPath("$.history[3].toUserName").value(receptionist.getDisplayName()))
			.andExpect(jsonPath("$.outcomeNote").value("Son drives him to the emergency department"));
		this.fixtures.get("/api/v1/receptionist/urgent/" + sessionId, this.nurse)
			.andExpect(jsonPath("$.session.status").value("ENDED"));
		String stored = this.jdbc.queryForObject(
				"select outcome_note from care_cases where id = uuid_to_bin(?)", String.class, caseId);
		assertThat(stored).doesNotContain("emergency");
	}

	@Test
	void aConversationHasOneOpenCaseWhoseUrgencyOnlyRises() throws Exception {
		String sessionId = start();
		send(sessionId, MEDIUM);
		send(sessionId, HIGH);
		String caseId = TestFixtures.read(this.fixtures.get(CASES, this.nurse)
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].urgency").value("HIGH")), "$[0].id");
		this.fixtures.get(CASES + "/" + caseId, this.nurse)
			.andExpect(jsonPath("$.history[*].type").value(contains("OPENED", "RAISED")))
			.andExpect(jsonPath("$.history[0].urgency").value("MEDIUM"))
			.andExpect(jsonPath("$.history[1].urgency").value("HIGH"));
		Integer minutes = this.jdbc.queryForObject(
				"select timestampdiff(minute, utc_timestamp(), due_at) from care_cases where id = uuid_to_bin(?)",
				Integer.class, caseId);
		assertThat(minutes).isLessThanOrEqualTo(2);
	}

	@Test
	void takingOverFromTheUrgentListTakesTheCase() throws Exception {
		String sessionId = conversation(MEDIUM);
		this.fixtures.post("/api/v1/receptionist/urgent/" + sessionId + "/take-over", this.nurse, null)
			.andExpect(status().isOk());
		this.fixtures.get(CASES, this.nurse)
			.andExpect(jsonPath("$[0].state").value("TAKEN"))
			.andExpect(jsonPath("$[0].assignedTo").value(this.nurseUser.getId().toString()));
	}

	@Test
	void responseTimesCountWhatCameInAndHowQuicklyItWasTaken() throws Exception {
		String taken = conversation(MEDIUM);
		conversation(HIGH);
		this.jdbc.update("update care_cases set opened_at = opened_at - interval 10 minute where session_id = uuid_to_bin(?)",
				taken);
		this.fixtures.post("/api/v1/receptionist/urgent/" + taken + "/take-over", this.nurse, null)
			.andExpect(status().isOk());
		String path = "/api/v1/receptionist/response-times";
		this.fixtures.get(path, this.clinic.receptionist())
			.andExpect(jsonPath("$.days").value(7))
			.andExpect(jsonPath("$.careTaken.answered").value(1))
			.andExpect(jsonPath("$.careTaken.waiting").value(1))
			.andExpect(jsonPath("$.careTaken.medianSeconds").value(org.hamcrest.Matchers.greaterThanOrEqualTo(600)))
			.andExpect(jsonPath("$.careResolved.answered").value(0))
			.andExpect(jsonPath("$.careResolved.medianSeconds").isEmpty())
			.andExpect(jsonPath("$.careResolved.waiting").value(2));
		this.fixtures.get(path, this.fixtures.clinic().admin()).andExpect(jsonPath("$.careTaken.waiting").value(0));
		this.fixtures.get(path, this.nurse).andExpect(status().isForbidden());
		this.fixtures.get(path + "?days=31", this.clinic.admin()).andExpect(status().isBadRequest());
	}

	@Test
	void staffGoOnAndOffDuty() throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/care/duty", this.nurse, "{\"onDuty\":true}")
			.andExpect(status().isOk());
		this.fixtures.get("/api/v1/care/carers", this.clinic.receptionist())
			.andExpect(jsonPath("$[?(@.id == '%s')].onDutySince".formatted(this.nurseUser.getId())).isNotEmpty())
			.andExpect(jsonPath("$[*].role").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("DOCTOR"))));
		this.fixtures.call(HttpMethod.PUT, "/api/v1/care/duty", this.nurse, "{\"onDuty\":false}")
			.andExpect(jsonPath("$[?(@.id == '%s')].onDutySince".formatted(this.nurseUser.getId()))
				.value(org.hamcrest.Matchers.contains((Object) null)));
	}

	@Test
	void hospitalsAndRolesAreSeparated() throws Exception {
		String sessionId = conversation(HIGH);
		String caseId = TestFixtures.read(this.fixtures.get(CASES, this.nurse), "$[0].id");
		Clinic other = this.fixtures.clinic();
		User otherNurse = this.fixtures.user(Role.NURSE, other.hospital().getId());
		Session otherSession = this.fixtures.login(otherNurse);

		this.fixtures.get(CASES, otherSession).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(CASES + "/resolved", otherSession).andExpect(jsonPath("$.totalItems").value(0));
		this.fixtures.get(CASES + "/" + caseId, otherSession).andExpect(status().isNotFound());
		this.fixtures.post(CASES + "/" + caseId + "/take", otherSession, null).andExpect(status().isNotFound());
		this.fixtures.post(CASES + "/" + caseId + "/resolve", other.admin(), "{\"outcome\":\"OTHER\"}")
			.andExpect(status().isNotFound());
		this.fixtures.get("/api/v1/care/carers", otherSession)
			.andExpect(jsonPath("$[*].id").value(org.hamcrest.Matchers.not(
					org.hamcrest.Matchers.hasItem(this.nurseUser.getId().toString()))));

		this.fixtures.post(CASES + "/" + caseId + "/take", this.nurse, null).andExpect(status().isOk());
		handOver(caseId, this.nurse, otherNurse.getId()).andExpect(status().isBadRequest());

		for (Session user : List.of(this.clinic.doctor(), this.fixtures.login(this.fixtures.platformAdmin()))) {
			this.fixtures.get(CASES, user).andExpect(status().isForbidden());
		}
		assertThat(sessionId).isNotBlank();
	}

	private ResultActions handOver(String caseId, Session by, UUID to) throws Exception {
		return this.fixtures.post(CASES + "/" + caseId + "/hand-over", by, "{\"userId\":\"%s\"}".formatted(to));
	}

	private String conversation(String reply) throws Exception {
		String id = start();
		send(id, reply);
		return id;
	}

	private String start() throws Exception {
		this.ai.answer(200, StubAiService.GREETING);
		return TestFixtures.read(this.fixtures.post(SESSIONS, this.clinic.receptionist(), "{\"callerAgreed\":true}")
			.andExpect(status().isCreated()), "$.id");
	}

	private void send(String id, String reply) throws Exception {
		this.ai.answer(200, reply);
		this.fixtures.post(SESSIONS + "/" + id + "/messages", this.clinic.receptionist(), "{\"message\":\"help\"}")
			.andExpect(status().isOk());
	}

}
