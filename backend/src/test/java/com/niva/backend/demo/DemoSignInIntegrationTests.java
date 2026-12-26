package com.niva.backend.demo;

import java.util.List;
import java.util.Map;

import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Becoming a demo patient, in an application with the demo profile. The refusal without it is tested apart. */
@IntegrationTest
@ActiveProfiles({ "test", "demo" })
@TestPropertySource(properties = "niva.demo.password=" + TestFixtures.PASSWORD)
class DemoSignInIntegrationTests {

	private static final String HOSPITAL = "/api/v1/public/hospitals/demo";

	private static final String APPOINTMENTS = "/api/v1/my-care/appointments";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void theDemoHospitalOffersItsPatientsWithoutTheirNumbers() throws Exception {
		this.fixtures.get(HOSPITAL, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.demoPatients[*].id", contains("meenakshi", "devraj", "savitri", "nikhil")))
			.andExpect(jsonPath("$.demoPatients[1].name").value("Devraj Thakur"))
			.andExpect(jsonPath("$.demoPatients[1].language").value("HINDI"))
			.andExpect(jsonPath("$.demoPatients[1].story").value("MEDICINES"))
			.andExpect(content().string(not(containsString("90000000"))));
	}

	@Test
	void eachPatientHasWhatTheirStorySays() throws Exception {
		this.fixtures.get(APPOINTMENTS, session(signIn("meenakshi", null)))
			.andExpect(jsonPath("$.patientName").value("Meenakshi Kulkarni"))
			.andExpect(jsonPath("$.upcoming.length()").value(1));
		this.fixtures.get("/api/v1/my-care/medicines", session(signIn("devraj", null)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reminders[0].medicine").value("Vitamin C"))
			.andExpect(jsonPath("$.reminders[0].instructions").value("खाने के बाद"));
		this.fixtures.get(APPOINTMENTS, session(signIn("savitri", null)))
			.andExpect(jsonPath("$.family[0].fullName").value("Ananya Bhat"))
			.andExpect(jsonPath("$.upcoming[0].patientName").value("Ananya Bhat"));
		this.fixtures.get(APPOINTMENTS, session(signIn("nikhil", null)))
			.andExpect(jsonPath("$.patientName").value("Nikhil Fernandes"))
			.andExpect(jsonPath("$.upcoming").isEmpty());
	}

	@Test
	void everySignInIsInTheAccessLog() throws Exception {
		ResultActions first = signIn("nikhil", null);
		ResultActions second = signIn("nikhil", null);

		String token = TestFixtures.read(this.fixtures.post("/api/v1/auth/login", null, """
				{"email":"admin@demo.test","password":"%s"}""".formatted(TestFixtures.PASSWORD)), "$.accessToken");
		for (ResultActions signedIn : List.of(first, second)) {
			String conversation = TestFixtures.read(signedIn, "$.conversationId");
			this.fixtures
				.get("/api/v1/access-log?action=DEMO_SIGN_IN&actorId=" + conversation, new Session(token, null))
				.andExpect(jsonPath("$.totalItems").value(1))
				.andExpect(jsonPath("$.items[0].actorType").value("PATIENT"))
				.andExpect(jsonPath("$.items[0].recordType").value("PATIENT"))
				.andExpect(jsonPath("$.items[0].patientName").value("Nikhil Fernandes"));
		}
	}

	@Test
	void choosingAnotherPatientSignsTheFirstOut() throws Exception {
		ResultActions first = signIn("meenakshi", null);
		ResultActions second = signIn("devraj", cookie(first));

		this.fixtures.get(APPOINTMENTS, session(first)).andExpect(status().isConflict());
		resume(cookie(first)).andExpect(status().isNoContent());
		this.fixtures.get(APPOINTMENTS, session(second)).andExpect(jsonPath("$.patientName").value("Devraj Thakur"));
		// After reloading the page
		this.fixtures.get(APPOINTMENTS, session(resume(cookie(second)).andExpect(status().isOk())))
			.andExpect(jsonPath("$.patientName").value("Devraj Thakur"));
	}

	@Test
	void nobodyElseCanBeChosen() throws Exception {
		demo(HOSPITAL, "asha", null).andExpect(status().isNotFound()); // a patient of the demo hospital, not offered
		demo(HOSPITAL, "+919000000001", null).andExpect(status().isNotFound());
		demo(HOSPITAL, "", null).andExpect(status().isBadRequest());

		Clinic other = this.fixtures.clinic();
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", other.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		String elsewhere = "/api/v1/public/hospitals/" + other.hospital().getCode();
		this.fixtures.get(elsewhere, null).andExpect(jsonPath("$.demoPatients").isEmpty());
		demo(elsewhere, "nikhil", null).andExpect(status().isNotFound());
	}

	@Test
	void aFailedChoiceLeavesThePatientSignedIn() throws Exception {
		ResultActions first = signIn("nikhil", null);
		demo(HOSPITAL, "nobody", cookie(first)).andExpect(status().isNotFound());
		this.fixtures.get(APPOINTMENTS, session(first)).andExpect(status().isOk());
	}

	private ResultActions signIn(String patient, Cookie previous) throws Exception {
		Map<String, Object> before = counts();
		ResultActions signedIn = demo(HOSPITAL, patient, previous).andExpect(status().isOk());
		assertThat(counts().get("entries")).isEqualTo((Long) before.get("entries") + 1);
		assertThat(signedIn.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("HttpOnly");
		return signedIn;
	}

	private Map<String, Object> counts() {
		return this.jdbc.queryForMap("select count(*) as entries from access_log where action = 'DEMO_SIGN_IN'");
	}

	private ResultActions demo(String hospital, String patient, Cookie previous) throws Exception {
		return call(hospital + "/session/demo", previous,
				"{\"patient\":\"%s\",\"language\":\"ENGLISH\"}".formatted(patient));
	}

	private ResultActions resume(Cookie cookie) throws Exception {
		return call(HOSPITAL + "/session/resume", cookie, "{\"language\":\"ENGLISH\"}");
	}

	private ResultActions call(String path, Cookie cookie, String json) throws Exception {
		var request = post(path).contentType(MediaType.APPLICATION_JSON).content(json);
		return this.mvc.perform((cookie != null) ? request.cookie(cookie) : request);
	}

	private static Cookie cookie(ResultActions result) {
		return result.andReturn().getResponse().getCookie("niva_patient");
	}

	private static Session session(ResultActions signedIn) throws Exception {
		return new Session(TestFixtures.read(signedIn, "$.token"), null);
	}

}
