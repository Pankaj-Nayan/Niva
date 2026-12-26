package com.niva.backend.receptionist;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import com.jayway.jsonpath.JsonPath;
import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingSmsSender;
import com.niva.backend.support.StubAiService;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import com.nimbusds.jwt.SignedJWT;
import com.niva.backend.receptionist.application.Callbacks;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The chat on a hospital's website: strangers use it, so most of this is about what they can't do. */
@IntegrationTest
class PatientChatIntegrationTests {

	private static final String TOOLS = "/api/v1/ai-tools";

	private static final String MESSAGES = "/api/v1/patient-chat/messages";

	private static final String OTHER_PATIENT = "9876543210"; // registered by TestFixtures.clinic()

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private StubAiService ai;

	@Autowired
	private RecordingSmsSender sms;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private Callbacks callbacks;

	@Autowired
	private StringRedisTemplate redis;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private String phone;

	private String ip;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		offerChat(this.clinic, true).andExpect(status().isOk());
		this.phone = "+9191%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
		this.ip = randomIp();
		this.ai.answer(200, StubAiService.GREETING);
	}

	@Test
	void verifiedPatientChatsAndTheNumberReachesTheAssistant() throws Exception {
		this.fixtures.get(publicPath(this.clinic), null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value(this.clinic.hospital().getName()))
			.andExpect(jsonPath("$.countryCodes").value("+91"))
			.andExpect(jsonPath("$.demoPatients").isEmpty())
			.andExpect(jsonPath("$.length()").value(4));

		Session patient = verify(this.clinic, this.phone, "HINDI");
		assertThat(this.sms.sentTo(this.phone)).contains("आपका कोड", this.clinic.hospital().getName());
		assertThat(SignedJWT.parse(patient.accessToken()).getJWTClaimsSet().toString())
			.doesNotContain(this.phone.substring(3));
		send(patient, "Namaste").andExpect(status().isOk())
			.andExpect(jsonPath("$.reply").value("Hello!"))
			.andExpect(jsonPath("$.status").value("ACTIVE"));
		String request = this.ai.received().getFirst().body();
		assertThat(JsonPath.<String>read(request, "$.verifiedPhone")).isEqualTo(this.phone);
		assertThat(JsonPath.<String>read(request, "$.language")).isEqualTo("hi");

		this.fixtures.get("/api/v1/receptionist/sessions", this.clinic.receptionist())
			.andExpect(jsonPath("$.items[0].channel").value("PATIENT"))
			.andExpect(jsonPath("$.items[0].callerPhone").value(Masks.phone(this.phone)))
			.andExpect(jsonPath("$.items[0].startedBy").isEmpty());
		this.fixtures.post("/api/v1/patient-chat/end", patient, null).andExpect(status().isNoContent());
		send(patient, "hello?").andExpect(status().isConflict());
	}

	@Test
	void frontDeskWatchesConversationsLiveAndTakesOneOver() throws Exception {
		String live = "/api/v1/receptionist/live";
		MvcResult stream = this.mvc
			.perform(get(live + "/stream").header(HttpHeaders.AUTHORIZATION, this.clinic.receptionist().bearer()))
			.andExpect(request().asyncStarted())
			.andReturn();
		Session patient = verify(this.clinic, this.phone, "ENGLISH");
		String session = sessionOf(patient);
		this.fixtures.get(live, this.clinic.receptionist()).andExpect(jsonPath("$.length()").value(0)); // not written yet
		send(patient, "hello").andExpect(status().isOk());
		assertThat(stream.getResponse().getContentAsString()).contains("event:activity").contains(session)
			.doesNotContain(this.phone.substring(3), "hello");
		this.fixtures.get(live, this.clinic.receptionist())
			.andExpect(jsonPath("$[0].id").value(session))
			.andExpect(jsonPath("$[0].callerPhone").value(Masks.phone(this.phone)));

		Clinic other = this.fixtures.clinic();
		this.fixtures.get(live, other.receptionist()).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(live, this.clinic.doctor()).andExpect(status().isForbidden());

		this.fixtures.post("/api/v1/receptionist/urgent/" + session + "/take-over", this.clinic.receptionist(), null)
			.andExpect(jsonPath("$.status").value("HANDOFF"));
		assertThat(stream.getResponse().getContentAsString()).contains("HANDOFF");
		send(patient, "are you there?").andExpect(status().isConflict()); // the assistant stopped
		this.fixtures.post("/api/v1/receptionist/sessions/" + session + "/end", this.clinic.receptionist(), null)
			.andExpect(status().isOk());
		this.fixtures.get(live, this.clinic.receptionist()).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void emergencyIsPointedOutAndHandedToStaff() throws Exception {
		Session patient = verify(this.clinic, this.phone, "KANNADA");
		send(patient, "hello").andExpect(jsonPath("$.emergency").value(false));
		this.ai.answer(200, """
				{"reply":"112","intent":"EMERGENCY","awaitingConfirmation":false,"handoff":true,
				"handoffReason":"Possible emergency"}""");
		send(patient, "ede novu").andExpect(status().isOk())
			.andExpect(jsonPath("$.emergency").value(true))
			.andExpect(jsonPath("$.status").value("HANDOFF"));
		this.fixtures.get("/api/v1/receptionist/sessions?status=HANDOFF", this.clinic.receptionist())
			.andExpect(jsonPath("$.items[0].callerPhone").value(Masks.phone(this.phone)));
		// A nurse calls the caller back: the number is shown with a reason, and that is logged.
		Session nurse = this.fixtures.sessionOf(com.niva.backend.shared.security.Role.NURSE, this.clinic.hospital().getId());
		String session = sessionOf(patient);
		this.fixtures.post("/api/v1/receptionist/sessions/" + session + "/reveal", nurse, "{}")
			.andExpect(status().isBadRequest());
		this.fixtures.post("/api/v1/receptionist/sessions/" + session + "/reveal", nurse, "{\"reason\":\"CALLING_PATIENT\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.phone").value(this.phone));
		this.fixtures.post("/api/v1/receptionist/sessions/" + session + "/reveal", this.clinic.doctor(),
				"{\"reason\":\"OTHER\"}")
			.andExpect(status().isForbidden());
		this.fixtures.get("/api/v1/access-log?action=REVEALED&reason=CALLING_PATIENT", this.clinic.admin())
			.andExpect(jsonPath("$.items[0].recordId").value(session))
			.andExpect(jsonPath("$.items[0].reason").value("CALLING_PATIENT"));
	}

	@Test
	void whenTheAssistantFailsTheConversationGoesToStaffWhoCallBack() throws Exception {
		Session patient = verify(this.clinic, this.phone, "HINDI");
		String session = sessionOf(patient);
		this.ai.answer(503, "{\"detail\":\"internal detail\"}"); // a wrong key, a provider down, ...
		send(patient, "mujhe appointment chahiye").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("HANDOFF"))
			.andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.startsWith("सहायक अभी काम नहीं कर रहा है")))
			.andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("112")))
			.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("internal"))));
		this.fixtures.get("/api/v1/receptionist/sessions/" + session, this.clinic.receptionist())
			.andExpect(jsonPath("$.session.status").value("HANDOFF"))
			.andExpect(jsonPath("$.session.handoffReason").value("The assistant was not available"))
			.andExpect(jsonPath("$.session.callerPhone").value(Masks.phone(this.phone)))
			.andExpect(jsonPath("$.messages.length()").value(2))
			.andExpect(jsonPath("$.messages[0].content").value("mujhe appointment chahiye"));
		this.fixtures.get("/api/v1/receptionist/sessions?status=HANDOFF", this.clinic.receptionist())
			.andExpect(jsonPath("$.items[0].id").value(session));

		this.ai.answer(200, StubAiService.GREETING); // back (and forgets what it received), but staff have it now
		send(patient, "hello?").andExpect(status().isConflict());
		assertThat(this.ai.received()).as("the assistant no longer answers this conversation").isEmpty();
	}

	@Test
	void sourceOfAnAnswerIsShownAndKeptWithTheTranscript() throws Exception {
		Session patient = verify(this.clinic, this.phone, "ENGLISH");
		send(patient, "hello").andExpect(jsonPath("$.source").isEmpty());
		this.ai.answer(200, """
				{"reply":"From 16:00","intent":"INFORMATION","awaitingConfirmation":false,"handoff":false,
				"source":{"title":"Visiting rules","quote":"Visits from 16:00"}}""");
		send(patient, "visiting hours?").andExpect(jsonPath("$.source.title").value("Visiting rules"))
			.andExpect(jsonPath("$.source.quote").value("Visits from 16:00"));
		this.fixtures.get("/api/v1/receptionist/sessions/" + sessionOf(patient), this.clinic.receptionist())
			.andExpect(jsonPath("$.messages[1].source").isEmpty())
			.andExpect(jsonPath("$.messages[3].source.title").value("Visiting rules"));
	}

	@Test
	void theFrontDeskCountsItsWorkWithoutViewingAnybody() throws Exception {
		Session patient = verify(this.clinic, this.phone, "HINDI");
		this.fixtures.post(TOOLS + "/callbacks", toolsOf(patient), "{\"question\":\"Is there parking?\"}")
			.andExpect(status().isOk());
		this.ai.answer(200, """
				{"reply":"One moment","intent":"HANDOFF","awaitingConfirmation":false,"handoff":true,
				"handoffReason":"Wants a person"}""");
		send(patient, "a person please").andExpect(status().isOk());

		String workload = "/api/v1/receptionist/workload";
		this.fixtures.get(workload, this.clinic.receptionist())
			.andExpect(jsonPath("$.length()").value(3))
			.andExpect(jsonPath("$.live").value(1))
			.andExpect(jsonPath("$.callbacks").value(1))
			.andExpect(jsonPath("$.handovers").value(1));
		this.fixtures.get("/api/v1/access-log?action=VIEWED", this.clinic.admin())
			.andExpect(jsonPath("$.items.length()").value(0));

		this.fixtures.get(workload, this.fixtures.clinic().admin())
			.andExpect(jsonPath("$.live").value(0))
			.andExpect(jsonPath("$.callbacks").value(0))
			.andExpect(jsonPath("$.handovers").value(0));
		this.fixtures.get(workload, this.clinic.doctor()).andExpect(status().isForbidden());
		this.fixtures.get(workload, null).andExpect(status().isUnauthorized());
	}

	@Test
	void questionWithoutAnApprovedAnswerBecomesATaskForStaff() throws Exception {
		Session tools = toolsOf(verify(this.clinic, this.phone, "HINDI"));
		String ask = "{\"question\":\"क्या पार्किंग है?\"}";
		String id = TestFixtures.read(this.fixtures.post(TOOLS + "/callbacks", tools, ask).andExpect(status().isOk()),
				"$.id");
		this.fixtures.post(TOOLS + "/callbacks", tools, ask).andExpect(jsonPath("$.id").value(id)); // repeated
		String callbacks = "/api/v1/receptionist/callbacks";
		this.fixtures.get(callbacks, this.clinic.receptionist())
			.andExpect(jsonPath("$.totalItems").value(1))
			.andExpect(jsonPath("$.items[0].phone").value(Masks.phone(this.phone)))
			.andExpect(jsonPath("$.items[0].language").value("HINDI"))
			.andExpect(jsonPath("$.items[0].question").value("क्या पार्किंग है?"));
		assertThat(this.jdbc.queryForList("select arguments from ai_audit_log where tool = 'request_callback'",
				String.class))
			.isNotEmpty()
			.noneMatch(arguments -> arguments.contains("पार्किंग"));

		Clinic other = this.fixtures.clinic();
		this.fixtures.get(callbacks, other.admin()).andExpect(jsonPath("$.totalItems").value(0));
		this.fixtures.post(callbacks + "/" + id + "/close", other.admin(), null).andExpect(status().isNotFound());
		this.fixtures.get(callbacks, this.clinic.doctor()).andExpect(status().isForbidden());

		this.fixtures.post(callbacks + "/" + id + "/close", this.clinic.receptionist(), null)
			.andExpect(jsonPath("$.status").value("DONE"))
			.andExpect(jsonPath("$.closedBy").isNotEmpty());
		this.fixtures.get(callbacks, this.clinic.receptionist()).andExpect(jsonPath("$.totalItems").value(0));
		this.fixtures.get(callbacks + "?status=DONE", this.clinic.receptionist())
			.andExpect(jsonPath("$.totalItems").value(1));

		// Closed ones are deleted with the transcripts, open ones stay.
		this.fixtures.post(TOOLS + "/callbacks", tools, "{\"question\":\"Still open\"}").andExpect(status().isOk());
		this.jdbc.update("update receptionist_callbacks set closed_at = timestampadd(day, -31, closed_at), "
				+ "created_at = timestampadd(day, -31, created_at) where session_id = uuid_to_bin(?)",
				this.jdbc.queryForObject(
						"select bin_to_uuid(session_id) from receptionist_callbacks where id = uuid_to_bin(?)",
						String.class, id));
		TenantContext.runAs(TenantScope.platformWide(), this.callbacks::purgeClosed);
		this.fixtures.get(callbacks + "?status=DONE", this.clinic.receptionist())
			.andExpect(jsonPath("$.totalItems").value(0));
		this.fixtures.get(callbacks, this.clinic.receptionist()).andExpect(jsonPath("$.totalItems").value(1));
	}

	@Test
	void oneConversationCannotFloodStaffWithTasks() throws Exception {
		Session tools = toolsOf(verify(this.clinic, this.phone, "ENGLISH"));
		for (int i = 0; i < 5; i++) {
			this.fixtures.post(TOOLS + "/callbacks", tools, "{\"question\":\"Question " + i + "\"}")
				.andExpect(status().isOk());
		}
		this.fixtures.post(TOOLS + "/callbacks", tools, "{\"question\":\"One more\"}").andExpect(status().isConflict());
	}

	@Test
	void assistantReadsOnlyItsHospitalsInformation() throws Exception {
		String text = "{\"title\":\"Parking\",\"topic\":\"OTHER\",\"content\":\"%s\"}";
		String mine = TestFixtures.read(
				this.fixtures.post("/api/v1/information", this.clinic.admin(), text.formatted("Free for patients")),
				"$.id");
		Clinic other = this.fixtures.clinic();
		String foreign = TestFixtures
			.read(this.fixtures.post("/api/v1/information", other.admin(), text.formatted("Closed")), "$.id");
		Session tools = toolsOf(verify(this.clinic, this.phone, "ENGLISH"));
		this.fixtures.get(TOOLS + "/information", tools)
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(mine))
			.andExpect(jsonPath("$[0].content").doesNotExist());
		this.fixtures.get(TOOLS + "/information/" + mine, tools)
			.andExpect(jsonPath("$.content").value("Free for patients"));
		this.fixtures.get(TOOLS + "/information/" + foreign, tools).andExpect(status().isNotFound());
	}

	@Test
	void toolsRefuseEveryOtherPatientWhateverTheModelAsks() throws Exception {
		String foreign = TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(),
				booking(this.clinic.patientId(), "10:00")), "$.id");
		Session tools = toolsOf(verify(this.clinic, this.phone, "ENGLISH"));
		String theirs = "{\"phone\":\"" + OTHER_PATIENT + "\"}";
		String mine = "{\"phone\":\"" + this.phone + "\"}";
		String path = TOOLS + "/appointments/" + foreign;

		// With the other patient's number, and with the caller's own number for the other's appointment
		this.fixtures.post(TOOLS + "/appointments/search", tools, theirs).andExpect(status().isBadRequest());
		this.fixtures.post(TOOLS + "/patients/find-or-create", tools,
				"{\"fullName\":\"X Y\",\"phone\":\"" + OTHER_PATIENT + "\"}")
			.andExpect(status().isBadRequest());
		this.fixtures.post(path + "/cancel", tools, theirs).andExpect(status().isBadRequest());
		this.fixtures.post(path + "/cancel", tools, mine).andExpect(status().isNotFound());
		String move = "\"startAt\":\"" + this.clinic.slot(2, "11:00") + "\"}";
		this.fixtures.post(path + "/reschedule", tools, theirs.replace("}", "," + move))
			.andExpect(status().isBadRequest());
		this.fixtures.post(path + "/reschedule", tools, mine.replace("}", "," + move)).andExpect(status().isNotFound());
		book(tools, this.clinic.patientId()).andExpect(status().isNotFound());
		this.fixtures.post(TOOLS + "/appointments/search", tools, mine)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$").isEmpty());
		this.fixtures.get("/api/v1/appointments/" + foreign, this.clinic.receptionist())
			.andExpect(jsonPath("$.status").value("BOOKED"));
	}

	@Test
	void patientManagesTheirOwnAppointmentAndGetsAnSms() throws Exception {
		Session tools = toolsOf(verify(this.clinic, this.phone, "KANNADA"));
		String mine = "{\"phone\":\"" + this.phone + "\"}";
		String patientId = TestFixtures.read(this.fixtures
			.post(TOOLS + "/patients/find-or-create", tools, mine.replace("}", ",\"fullName\":\"Ravi Kumar\"}"))
			.andExpect(jsonPath("$.created").value(true)), "$.id");
		String id = TestFixtures.read(book(tools, UUID.fromString(patientId)).andExpect(status().isCreated()), "$.id");
		this.fixtures.post(TOOLS + "/appointments/search", tools, mine).andExpect(jsonPath("$[0].id").value(id));
		Awaitility.await().until(() -> {
			this.dispatcher.dispatchDue();
			return this.sms.sentTo(this.phone).contains("Dr. Rao");
		});
		this.fixtures.post(TOOLS + "/appointments/" + id + "/cancel", tools, mine)
			.andExpect(jsonPath("$.status").value("CANCELLED"));
	}

	@Test
	void patientTokenOpensNothingElse() throws Exception {
		Session patient = verify(this.clinic, this.phone, "ENGLISH");
		for (String path : List.of("/api/v1/patients", "/api/v1/appointments", "/api/v1/hospital",
				"/api/v1/receptionist/sessions", TOOLS + "/hospital")) {
			this.fixtures.get(path, patient).andExpect(status().isUnauthorized());
		}
		this.fixtures.post(MESSAGES, null, "{\"message\":\"hi\"}").andExpect(status().isUnauthorized());
		for (Session user : List.of(this.clinic.admin(), this.clinic.receptionist())) {
			this.fixtures.post(MESSAGES, user, "{\"message\":\"hi\"}").andExpect(status().isUnauthorized());
		}
		send(patient, "hi").andExpect(status().isOk());
		this.fixtures.post(MESSAGES, toolsOf(patient), "{\"message\":\"hi\"}").andExpect(status().isUnauthorized());
	}

	@Test
	void staffCannotWriteInAPatientsConversation() throws Exception {
		Session patient = verify(this.clinic, this.phone, "ENGLISH");
		String id = SignedJWT.parse(patient.accessToken()).getJWTClaimsSet().getStringClaim("session_id");
		this.fixtures.post("/api/v1/receptionist/sessions/" + id + "/messages", this.clinic.receptionist(),
				"{\"message\":\"yes\"}")
			.andExpect(status().isConflict());
		Clinic other = this.fixtures.clinic();
		this.fixtures.get("/api/v1/receptionist/sessions/" + id, other.admin()).andExpect(status().isNotFound());
	}

	@Test
	void codeWorksOnceForItsHospitalOnly() throws Exception {
		Clinic other = this.fixtures.clinic();
		offerChat(other, true);
		String id = requestCode(this.clinic, this.phone);
		String code = this.sms.codeSentTo(this.phone);
		confirm(other, id, code).andExpect(status().isBadRequest());
		confirm(this.clinic, UUID.randomUUID().toString(), code).andExpect(status().isBadRequest());
		confirm(this.clinic, id, code).andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
		confirm(this.clinic, id, code).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("The code is wrong or no longer valid"));
	}

	@Test
	void rightCodeUsedAtTheSameTimeWorksOnce() throws Exception {
		String id = requestCode(this.clinic, this.phone);
		String code = this.sms.codeSentTo(this.phone);
		Callable<Integer> attempt = () -> confirm(this.clinic, id, code).andReturn().getResponse().getStatus();
		try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
			List<Integer> results = executor.invokeAll(List.of(attempt, attempt, attempt, attempt))
				.stream()
				.map(Future::resultNow)
				.toList();
			assertThat(results).containsOnlyOnce(200).filteredOn(status -> status == 400).hasSize(3);
		}
	}

	@Test
	void codeIsUselessAfterFiveWrongOnesAndIsStoredHashed() throws Exception {
		String id = requestCode(this.clinic, this.phone);
		String code = this.sms.codeSentTo(this.phone);
		String key = "receptionist:verification:" + this.clinic.hospital().getId() + ":" + id;
		assertThat(this.redis.opsForValue().get(key)).doesNotContain(code);
		assertThat(this.redis.getExpire(key)).isBetween(1L, 300L);
		String wrong = code.equals("000000") ? "000001" : "000000";
		for (int i = 0; i < 5; i++) {
			confirm(this.clinic, id, wrong).andExpect(status().isBadRequest());
		}
		confirm(this.clinic, id, code).andExpect(status().isBadRequest());
	}

	@Test
	void codesAreLimitedPerNumberAndPerClient() throws Exception {
		for (int i = 0; i < 3; i++) {
			this.ip = randomIp();
			sendCode(this.clinic, this.phone).andExpect(status().isAccepted());
		}
		sendCode(this.clinic, this.phone).andExpect(status().isTooManyRequests());
		this.ip = randomIp();
		for (int i = 0; i < 10; i++) {
			sendCode(this.clinic, "+9192%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000)))
				.andExpect(status().isAccepted());
		}
		sendCode(this.clinic, "+919300000000").andExpect(status().isTooManyRequests());
	}

	@Test
	void theNextCodeForANumberHasToWaitUnlessTheFirstCouldNotBeSent() throws Exception {
		sendCodeRightAway(this.clinic, this.phone, "ENGLISH").andExpect(status().isAccepted())
			.andExpect(jsonPath("$.resendAfter").value(60));
		sendCodeRightAway(this.clinic, this.phone, "ENGLISH").andExpect(status().isTooManyRequests());
		assertThat(this.redis.opsForValue().get("rate-limit:patient-code:phone:" + sha256(this.phone))).isEqualTo("1");

		String other = "+9192%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
		this.sms.failFor(other);
		sendCodeRightAway(this.clinic, other, "ENGLISH").andExpect(status().isServiceUnavailable());
		sendCodeRightAway(this.clinic, other, "ENGLISH").andExpect(status().isServiceUnavailable());
	}

	@Test
	void aHospitalsCodesPerDayAreLimitedForItAlone() throws Exception {
		this.redis.opsForValue()
			.set("rate-limit:patient-code:hospital-day:" + this.clinic.hospital().getId(), "500", Duration.ofHours(1));
		sendCode(this.clinic, this.phone).andExpect(status().isTooManyRequests());
		Clinic other = this.fixtures.clinic();
		offerChat(other, true);
		sendCode(other, this.phone).andExpect(status().isAccepted());
	}

	@Test
	void phonesCanOfferTheCodeOnOurPageOnly() throws Exception {
		requestCode(this.clinic, this.phone);
		assertThat(this.sms.sentTo(this.phone)).endsWith("\n\n@localhost #" + this.sms.codeSentTo(this.phone));
	}

	@Test
	void answersDoNotRevealWhoIsAPatient() throws Exception {
		String known = "+91" + OTHER_PATIENT;
		this.redis.delete(this.redis.keys("*patient-code:phone:*")); // other tests may have used this number
		String first = sendCode(this.clinic, known).andExpect(status().isAccepted())
			.andReturn().getResponse().getContentAsString();
		String second = sendCode(this.clinic, this.phone).andExpect(status().isAccepted())
			.andReturn().getResponse().getContentAsString();
		assertThat(first.replaceAll("[0-9a-f]", "x")).isEqualTo(second.replaceAll("[0-9a-f]", "x"));
	}

	@Test
	void invalidNumbersOtherCountriesAndOutagesAreRefused() throws Exception {
		sendCode(this.clinic, "12").andExpect(status().isBadRequest());
		sendCode(this.clinic, "+14155552671").andExpect(status().isBadRequest());
		this.sms.failFor(this.phone);
		sendCode(this.clinic, this.phone).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.detail").value("The code could not be sent. Try again."));
		String landline = "+918012345678";
		this.sms.refuse(landline);
		sendCode(this.clinic, landline).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("This number can't receive text messages"));
	}

	@Test
	void chatIsClosedUntilTheHospitalOpensItAndWhenItIsSuspended() throws Exception {
		Clinic closed = this.fixtures.clinic();
		this.fixtures.get(publicPath(closed), null).andExpect(status().isNotFound());
		sendCode(closed, this.phone).andExpect(status().isNotFound());
		this.fixtures.get("/api/v1/public/hospitals/no-such-hospital", null).andExpect(status().isNotFound());

		Session patient = verify(this.clinic, this.phone, "ENGLISH");
		offerChat(this.clinic, false);
		send(patient, "hi").andExpect(status().isConflict());
		offerChat(this.clinic, true);
		send(patient, "hi").andExpect(status().isOk());
		this.jdbc.update("update hospitals set status = 'SUSPENDED' where id = uuid_to_bin(?)",
				this.clinic.hospital().getId().toString());
		this.fixtures.get(publicPath(this.clinic), null).andExpect(status().isNotFound());
		send(patient, "hi").andExpect(status().isConflict());
	}

	@Test
	void messagesAreRateLimited() throws Exception {
		Session patient = verify(this.clinic, this.phone, "ENGLISH");
		for (int i = 0; i < 10; i++) {
			send(patient, "hi").andExpect(status().isOk());
		}
		send(patient, "hi").andExpect(status().isTooManyRequests());
	}

	@Test
	void numbersAreForgottenWithTheTranscriptButNotWhileStaffHaveToCallBack() throws Exception {
		String done = sessionOf(verify(this.clinic, this.phone, "ENGLISH"));
		String waiting = sessionOf(verify(this.clinic, this.phone, "ENGLISH"));
		this.jdbc.update("update receptionist_sessions set last_activity_at = utc_timestamp() - interval 31 day, "
				+ "status = if(id = uuid_to_bin(?), 'HANDOFF', 'ENDED') where id in (uuid_to_bin(?), uuid_to_bin(?))",
				waiting, waiting, done);
		this.chat.purgeExpiredTranscripts();
		assertThat(phoneOf(done)).isNull();
		assertThat(phoneOf(waiting)).isEqualTo(this.phone);
	}

	/** Verified, and agreed to the assistant. */
	private Session verify(Clinic at, String number, String language) throws Exception {
		Session patient = verifyWithoutConsent(at, number, language);
		agree(patient, "2026-12").andExpect(status().isNoContent());
		return patient;
	}

	private ResultActions agree(Session patient, String noticeVersion) throws Exception {
		return this.fixtures.post("/api/v1/patient-chat/consent", patient, "{\"noticeVersion\":\"" + noticeVersion + "\"}");
	}

	private Session verifyWithoutConsent(Clinic at, String number, String language) throws Exception {
		String id = TestFixtures.read(sendCode(at, number, language).andExpect(status().isAccepted()), "$.id");
		return new Session(TestFixtures.read(
				confirm(at, id, this.sms.codeSentTo(number)).andExpect(status().isOk()), "$.token"), null);
	}

	private String requestCode(Clinic at, String number) throws Exception {
		return TestFixtures.read(sendCode(at, number).andExpect(status().isAccepted()), "$.id");
	}

	@Test
	void aNumberGetsFewCodesPerDay() throws Exception {
		for (int i = 0; i < 10; i++) {
			this.ip = randomIp();
			sendCode(this.clinic, this.phone).andExpect(status().isAccepted());
			this.redis.delete("rate-limit:patient-code:phone:" + sha256(this.phone)); // as if 15 minutes had passed
		}
		this.ip = randomIp();
		sendCode(this.clinic, this.phone).andExpect(status().isTooManyRequests());
		sendCode(this.fixtures.clinic(), this.phone).andExpect(status().isNotFound());
	}

	@Test
	void oneNumberCannotUseUpTheChatOfAHospital() throws Exception {
		send(verify(this.clinic, this.phone, "ENGLISH"), "hi").andExpect(status().isOk());
		this.redis.opsForValue().set("rate-limit:patient-chat-phone:" + sha256(this.phone), "100", Duration.ofHours(1));
		send(verify(this.clinic, this.phone, "ENGLISH"), "hi").andExpect(status().isTooManyRequests()); // a new session
		String other = "+9192%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
		send(verify(this.clinic, other, "ENGLISH"), "hi").andExpect(status().isOk());
	}

	@Test
	void publicPagesAreLimitedPerClient() throws Exception {
		String unknown = UUID.randomUUID().toString();
		for (int i = 0; i < 120; i++) {
			confirm(this.clinic, unknown, "123456").andExpect(status().isBadRequest());
		}
		confirm(this.clinic, unknown, "123456").andExpect(status().isTooManyRequests());
		this.mvc.perform(get(publicPath(this.clinic)).with(from(this.ip))).andExpect(status().isTooManyRequests());
		this.mvc.perform(get(publicPath(this.clinic)).with(from(randomIp()))).andExpect(status().isOk());
	}

	@Test
	void nothingReachesTheAssistantBeforeThePatientAgrees() throws Exception {
		Session patient = verifyWithoutConsent(this.clinic, this.phone, "HINDI");
		send(patient, "hello").andExpect(status().isConflict());
		this.fixtures.get("/api/v1/my-care/appointments", patient).andExpect(status().isOk());
		agree(patient, "2020-01").andExpect(status().isBadRequest());
		send(patient, "hello").andExpect(status().isConflict());

		agree(patient, "2026-12").andExpect(status().isNoContent());
		agree(patient, "2026-12").andExpect(status().isNoContent());
		send(patient, "hello").andExpect(status().isOk());
		this.fixtures.get("/api/v1/receptionist/sessions/" + sessionOf(patient), this.clinic.admin())
			.andExpect(jsonPath("$.consent.agreedAt").isNotEmpty())
			.andExpect(jsonPath("$.consent.recordedBy").isEmpty())
			.andExpect(jsonPath("$.messages.length()").value(2));

		this.fixtures.post("/api/v1/patient-chat/consent", this.clinic.receptionist(), "{\"noticeVersion\":\"2026-12\"}")
			.andExpect(status().isUnauthorized());
	}

	private static String sha256(String value) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
	}

	private static RequestPostProcessor from(String ip) {
		return request -> {
			request.setRemoteAddr(ip);
			return request;
		};
	}

	private ResultActions sendCode(Clinic at, String number) throws Exception {
		return sendCode(at, number, "ENGLISH");
	}

	/** As if the last code for the number was sent a while ago. */
	private ResultActions sendCode(Clinic at, String number, String language) throws Exception {
		this.fixtures.forgetCooldown(number);
		return sendCodeRightAway(at, number, language);
	}

	private ResultActions sendCodeRightAway(Clinic at, String number, String language) throws Exception {
		return this.mvc.perform(post(publicPath(at) + "/verifications").with(from(this.ip))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"phone\":\"%s\",\"language\":\"%s\"}".formatted(number, language)));
	}

	private ResultActions confirm(Clinic at, String id, String code) throws Exception {
		return this.mvc.perform(post(publicPath(at) + "/verifications/" + id + "/confirm").with(from(this.ip))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"" + code + "\"}"));
	}

	private ResultActions send(Session patient, String message) throws Exception {
		return this.fixtures.post(MESSAGES, patient, "{\"message\":\"" + message + "\"}");
	}

	/** The token the AI service gets for the tools when this patient writes something. */
	private Session toolsOf(Session patient) throws Exception {
		send(patient, "hi").andExpect(status().isOk());
		return new Session(JsonPath.read(this.ai.received().getLast().body(), "$.toolToken"), null);
	}

	private ResultActions book(Session tools, UUID patientId) throws Exception {
		return this.mvc.perform(post(TOOLS + "/appointments").header(HttpHeaders.AUTHORIZATION, tools.bearer())
			.header("Idempotency-Key", UUID.randomUUID().toString())
			.contentType(MediaType.APPLICATION_JSON)
			.content(booking(patientId, "12:00")));
	}

	private String booking(UUID patientId, String time) {
		return "{\"patientId\":\"%s\",\"doctorId\":\"%s\",\"startAt\":\"%s\"}".formatted(patientId,
				this.clinic.doctorId(), this.clinic.slot(2, time));
	}

	private ResultActions offerChat(Clinic at, boolean open) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", at.admin(),
				"{\"enabled\":true,\"widgetEnabled\":%s,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}"
					.formatted(open));
	}

	private static String sessionOf(Session patient) throws Exception {
		return SignedJWT.parse(patient.accessToken()).getJWTClaimsSet().getStringClaim("session_id");
	}

	private String phoneOf(String sessionId) {
		return this.jdbc.queryForObject("select verified_phone from receptionist_sessions where id = uuid_to_bin(?)",
				String.class, sessionId);
	}

	private static String publicPath(Clinic at) {
		return "/api/v1/public/hospitals/" + at.hospital().getCode();
	}

	private static String randomIp() {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		return "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256));
	}

}
