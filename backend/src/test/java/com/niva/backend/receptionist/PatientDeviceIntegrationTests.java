package com.niva.backend.receptionist;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.niva.backend.receptionist.application.PatientDevices;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingSmsSender;
import com.niva.backend.support.StubAiService;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Patients who stay signed in: how long, on which device, and how that ends. */
@IntegrationTest
class PatientDeviceIntegrationTests {

	private static final String COOKIE = "niva_patient";

	private static final String DEVICES = "/api/v1/my-care/devices";

	private static final String APPOINTMENTS = "/api/v1/my-care/appointments";

	private static final String IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 "
			+ "(KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private RecordingSmsSender sms;

	@Autowired
	private StubAiService ai;

	@Autowired
	private PatientDevices devices;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private String phone;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		open(this.clinic, true);
		this.phone = randomPhone();
		this.ai.answer(200, StubAiService.GREETING);
	}

	@Test
	void aRememberedDeviceContinuesWithoutACodeAndGetsANewTokenEachTime() throws Exception {
		ResultActions first = signIn(this.clinic, this.phone, true);
		String header = first.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(header).contains("HttpOnly", "Secure", "SameSite=Strict", "Max-Age=2592000",
				"Path=/api/v1/public/hospitals/" + this.clinic.hospital().getCode() + "/session");
		Cookie cookie = cookie(first);
		assertThat(first.andReturn().getResponse().getContentAsString()).doesNotContain(cookie.getValue());

		ResultActions resumed = resume(this.clinic, cookie).andExpect(status().isOk());
		assertThat(cookie(resumed).getValue()).isNotEqualTo(cookie.getValue());
		assertThat(conversation(resumed)).isEqualTo(conversation(first));
		this.fixtures.get(APPOINTMENTS, session(resumed)).andExpect(status().isOk());
		assertThat(this.jdbc.queryForList("select token_hash from patient_devices", String.class))
			.noneMatch(cookie.getValue()::contains);
	}

	@Test
	void withoutRememberNothingIsKept() throws Exception {
		ResultActions signedIn = signIn(this.clinic, this.phone, false);
		assertThat(signedIn.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
		this.fixtures.get(DEVICES, session(signedIn)).andExpect(jsonPath("$").isEmpty());
		resume(this.clinic, null).andExpect(status().isNoContent());
		resume(this.clinic, new Cookie(COOKIE, "nonsense")).andExpect(status().isNoContent());
	}

	@Test
	void aLostAnswerDoesNotSignThePatientOut() throws Exception {
		Cookie old = cookie(signIn(this.clinic, this.phone, true));
		resume(this.clinic, old).andExpect(status().isOk()); // never arrives
		Cookie next = cookie(resume(this.clinic, old).andExpect(status().isOk()));
		resume(this.clinic, next).andExpect(status().isOk());
	}

	@Test
	void aCopiedTokenSignsTheDeviceOut() throws Exception {
		ResultActions first = signIn(this.clinic, this.phone, true);
		Cookie copied = cookie(first);
		Cookie next = cookie(resume(this.clinic, copied));
		Cookie latest = cookie(resume(this.clinic, next));

		resume(this.clinic, copied).andExpect(status().isNoContent());
		resume(this.clinic, latest).andExpect(status().isNoContent());
		this.fixtures.get(APPOINTMENTS, session(first)).andExpect(status().isConflict());
	}

	@Test
	void devicesAreListedAndSignedOutAtOnce() throws Exception {
		ResultActions lost = signIn(this.clinic, this.phone, true);
		ResultActions current = signIn(this.clinic, this.phone, true);
		ResultActions stranger = signIn(this.clinic, randomPhone(), true);
		ResultActions list = this.fixtures.get(DEVICES, session(current))
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].current").value(true))
			.andExpect(jsonPath("$[1].current").value(false))
			.andExpect(jsonPath("$[1].name").value("iPhone, Safari"));
		String path = DEVICES + "/" + TestFixtures.<String>read(list, "$[1].id");

		delete(path, stranger).andExpect(status().isNotFound());
		delete(path, current).andExpect(status().isNoContent());
		this.fixtures.get(APPOINTMENTS, session(lost)).andExpect(status().isConflict());
		this.fixtures.post("/api/v1/patient-chat/messages", session(lost), "{\"message\":\"hi\"}")
			.andExpect(status().isConflict());
		resume(this.clinic, cookie(lost)).andExpect(status().isNoContent());
		this.fixtures.get(APPOINTMENTS, session(current)).andExpect(status().isOk());
	}

	@Test
	void signingOutEndsTheDeviceAndRemovesTheCookie() throws Exception {
		ResultActions signedIn = signIn(this.clinic, this.phone, true);
		Cookie removed = cookie(call(this.clinic, "end", cookie(signedIn), "{}").andExpect(status().isNoContent()));
		assertThat(removed.getMaxAge()).isZero();
		resume(this.clinic, cookie(signedIn)).andExpect(status().isNoContent());
		this.fixtures.get(APPOINTMENTS, session(signedIn)).andExpect(status().isConflict());
	}

	@Test
	void aDeviceIsKnownAtItsHospitalOnly() throws Exception {
		Clinic other = this.fixtures.clinic();
		open(other, true);
		ResultActions here = signIn(this.clinic, this.phone, true);
		resume(other, cookie(here)).andExpect(status().isNoContent());
		resume(this.clinic, cookie(here)).andExpect(status().isOk()); // the attempt elsewhere changed nothing

		ResultActions there = signIn(other, this.phone, true); // the same person
		this.fixtures.get(DEVICES, session(there)).andExpect(jsonPath("$.length()").value(1));
		String id = TestFixtures.read(this.fixtures.get(DEVICES, session(here)), "$[0].id");
		delete(DEVICES + "/" + id, there).andExpect(status().isNotFound());
	}

	@Test
	void staffTokensAndToolsHaveNoDevices() throws Exception {
		this.fixtures.get(DEVICES, this.clinic.admin()).andExpect(status().isUnauthorized());
		this.fixtures.get(DEVICES, null).andExpect(status().isUnauthorized());
	}

	@Test
	void devicesAreForgottenThirtyDaysAfterTheLastVisit() throws Exception {
		Cookie cookie = cookie(signIn(this.clinic, this.phone, true));
		this.jdbc.update("update patient_devices set expires_at = utc_timestamp() + interval 1 day where phone = ?",
				this.phone);
		Cookie next = cookie(resume(this.clinic, cookie).andExpect(status().isOk()));
		assertThat(this.jdbc.queryForObject(
				"select timestampdiff(day, utc_timestamp(), expires_at) from patient_devices where phone = ?",
				Integer.class, this.phone))
			.isBetween(29, 30);

		this.jdbc.update("update patient_devices set expires_at = utc_timestamp() - interval 1 minute where phone = ?",
				this.phone);
		resume(this.clinic, next).andExpect(status().isNoContent());
		this.devices.purgeExpired();
		assertThat(count()).isZero();
	}

	@Test
	void closingTheOnlineAccessStopsRememberedDevicesToo() throws Exception {
		Cookie cookie = cookie(signIn(this.clinic, this.phone, true));
		open(this.clinic, false);
		resume(this.clinic, cookie).andExpect(status().isNotFound());
		open(this.clinic, true);
		resume(this.clinic, cookie).andExpect(status().isOk());
	}

	@Test
	void theConversationGoesOnUntilThePatientWantsANewOne() throws Exception {
		ResultActions first = signIn(this.clinic, this.phone, true);
		Session session = session(first);
		String conversation = "/api/v1/patient-chat/conversation";
		this.fixtures.get(conversation, session)
			.andExpect(jsonPath("$.agreed").value(false))
			.andExpect(jsonPath("$.messages").isEmpty());
		this.fixtures.get("/api/v1/receptionist/sessions", this.clinic.receptionist())
			.andExpect(jsonPath("$.totalItems").value(0)); // nothing for staff to see yet
		this.fixtures.post("/api/v1/patient-chat/consent", session, "{\"noticeVersion\":\"2026-12\"}");
		this.fixtures.post("/api/v1/patient-chat/messages", session, "{\"message\":\"hi\"}").andExpect(status().isOk());

		ResultActions reloaded = resume(this.clinic, cookie(first));
		assertThat(conversation(reloaded)).isEqualTo(conversation(first));
		this.fixtures.get(conversation, session(reloaded))
			.andExpect(jsonPath("$.agreed").value(true))
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.messages[0].author").value("CALLER"))
			.andExpect(jsonPath("$.messages[0].content").value("hi"))
			.andExpect(jsonPath("$.messages.length()").value(2));

		this.fixtures.post("/api/v1/patient-chat/end", session(reloaded), null).andExpect(status().isNoContent());
		this.fixtures.get(APPOINTMENTS, session(reloaded)).andExpect(status().isOk());
		ResultActions fresh = resume(this.clinic, cookie(reloaded));
		assertThat(conversation(fresh)).isNotEqualTo(conversation(first));
		ResultActions asked = call(this.clinic, "resume", cookie(fresh),
				"{\"language\":\"HINDI\",\"newConversation\":true}");
		assertThat(conversation(asked)).isNotEqualTo(conversation(fresh));
		this.fixtures.get(conversation, session(asked)).andExpect(jsonPath("$.language").value("HINDI"));
	}

	@Test
	void oneNumberHasAtMostTenDevices() throws Exception {
		Cookie first = cookie(signIn(this.clinic, this.phone, true));
		this.jdbc.update("update patient_devices set last_used_at = utc_timestamp() - interval 1 day where phone = ?",
				this.phone);
		for (int i = 0; i < 9; i++) {
			this.jdbc.update("""
					insert into patient_devices (id, hospital_id, phone, name, token_hash, created_at, last_used_at,
						expires_at, version)
					select uuid_to_bin(uuid()), hospital_id, phone, name, repeat('0', 64), created_at, utc_timestamp(),
						expires_at, 0
					from patient_devices where phone = ? limit 1""", this.phone);
		}
		signIn(this.clinic, this.phone, true);
		assertThat(count()).isEqualTo(10);
		resume(this.clinic, first).andExpect(status().isNoContent());
	}

	private Integer count() {
		return this.jdbc.queryForObject("select count(*) from patient_devices where phone = ?", Integer.class, this.phone);
	}

	private ResultActions signIn(Clinic at, String number, boolean remember) throws Exception {
		String path = path(at) + "/verifications";
		String id = TestFixtures.read(this.mvc
			.perform(post(path).with(request -> {
				request.setRemoteAddr("10.9." + ThreadLocalRandom.current().nextInt(256) + "."
						+ ThreadLocalRandom.current().nextInt(256));
				return request;
			})
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"phone\":\"%s\",\"language\":\"ENGLISH\"}".formatted(number)))
			.andExpect(status().isAccepted()), "$.id");
		this.fixtures.forgetCooldown(number);
		return this.mvc
			.perform(post(path + "/" + id + "/confirm").header(HttpHeaders.USER_AGENT, IPHONE)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\":\"%s\",\"remember\":%s}".formatted(this.sms.codeSentTo(number), remember)))
			.andExpect(status().isOk());
	}

	private ResultActions resume(Clinic at, Cookie cookie) throws Exception {
		return call(at, "resume", cookie, "{\"language\":\"ENGLISH\"}");
	}

	private ResultActions call(Clinic at, String action, Cookie cookie, String json) throws Exception {
		var request = post(path(at) + "/session/" + action).contentType(MediaType.APPLICATION_JSON).content(json);
		return this.mvc.perform((cookie != null) ? request.cookie(cookie) : request);
	}

	private ResultActions delete(String path, ResultActions signedIn) throws Exception {
		return this.fixtures.call(HttpMethod.DELETE, path, session(signedIn), null);
	}

	private void open(Clinic at, boolean open) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", at.admin(),
				"{\"enabled\":true,\"widgetEnabled\":%s,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}"
					.formatted(open))
			.andExpect(status().isOk());
	}

	private static Cookie cookie(ResultActions result) {
		return result.andReturn().getResponse().getCookie(COOKIE);
	}

	private static Session session(ResultActions signedIn) throws Exception {
		return new Session(TestFixtures.read(signedIn, "$.token"), null);
	}

	private static UUID conversation(ResultActions signedIn) throws Exception {
		String id = TestFixtures.read(signedIn, "$.conversationId");
		assertThat(SignedJWT.parse(session(signedIn).accessToken()).getJWTClaimsSet().getStringClaim("session_id"))
			.isEqualTo(id);
		return UUID.fromString(id);
	}

	private static String path(Clinic at) {
		return "/api/v1/public/hospitals/" + at.hospital().getCode();
	}

	private static String randomPhone() {
		return "+9194%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
	}

}
