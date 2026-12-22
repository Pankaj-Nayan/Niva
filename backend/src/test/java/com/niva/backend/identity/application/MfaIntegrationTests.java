package com.niva.backend.identity.application;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
@TestPropertySource(properties = { "niva.identity.mfa.required-roles=HOSPITAL_ADMIN,PLATFORM_ADMIN",
		"niva.identity.login-attempts.max-per-ip=40" })
class MfaIntegrationTests {

	private static final String COOKIE = "niva_refresh";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private JdbcTemplate jdbc;

	private Hospital hospital;

	private User admin;

	@BeforeEach
	void setUp() {
		this.hospital = this.fixtures.hospital();
		this.admin = this.fixtures.user(Role.HOSPITAL_ADMIN, this.hospital.getId());
	}

	@Test
	void adminsMustSetItUpAndThenEnterACodeAtEachLogin() throws Exception {
		Device device = setUp(this.admin);
		assertThat(device.recoveryCodes()).hasSize(10).allMatch(code -> code.matches("(\\w{4}-){3}\\w{4}"));
		this.fixtures.get("/api/v1/staff", device.session())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].mfaEnabled").value(true));
		assertThat(this.jdbc.queryForObject("select secret from identity_mfa where user_id = uuid_to_bin(?)",
				String.class, this.admin.getId().toString()))
			.startsWith("v1.")
			.doesNotContain(device.secret());

		String challenge = challenge(this.admin, "VERIFY");
		verify(challenge, "000000").andExpect(status().isBadRequest());
		verify(challenge, device.code(0)).andExpect(status().isBadRequest()); // spent for the setup
		verify(challenge, device.code(1)).andExpect(status().isOk())
			.andExpect(cookie().httpOnly(COOKIE, true))
			.andExpect(jsonPath("$.accessToken").isNotEmpty());
		verify(challenge, device.code(1)).andExpect(status().isUnauthorized()); // the challenge is used up
	}

	@Test
	void passwordAloneOpensNothing() throws Exception {
		login(this.admin).andExpect(status().isAccepted())
			.andExpect(cookie().doesNotExist(COOKIE))
			.andExpect(jsonPath("$.accessToken").doesNotExist());
		String challenge = challenge(this.admin, "SETUP");
		this.fixtures.get("/api/v1/staff", new Session(challenge, null)).andExpect(status().isUnauthorized());
		// A challenge for one step doesn't work for the other.
		setUp(this.admin);
		String second = challenge(this.admin, "VERIFY");
		beginSetup(second).andExpect(status().isUnauthorized());
		confirmSetup(second, "000000").andExpect(status().isUnauthorized());
	}

	@Test
	void otherRolesLogInWithThePasswordOnly() throws Exception {
		login(this.fixtures.user(Role.RECEPTIONIST, this.hospital.getId())).andExpect(status().isOk());
		challenge(this.fixtures.platformAdmin(), "SETUP");
	}

	@Test
	void eachCodeWorksOnceEvenAtTheSameTime() throws Exception {
		Device device = setUp(this.admin);
		String first = challenge(this.admin, "VERIFY");
		String second = challenge(this.admin, "VERIFY");
		String code = device.code(1);
		Callable<Integer> one = () -> verify(first, code).andReturn().getResponse().getStatus();
		Callable<Integer> two = () -> verify(second, code).andReturn().getResponse().getStatus();
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			assertThat(executor.invokeAll(List.of(one, two)).stream().map(Future::resultNow))
				.containsExactlyInAnyOrder(200, 400);
		}
	}

	@Test
	void guessingCodesLocksTheAccountAndANewLoginDoesNotResetTheCount() throws Exception {
		Device device = setUp(this.admin);
		String challenge = challenge(this.admin, "VERIFY");
		verify(challenge, "000000").andExpect(status().isBadRequest());
		verify(challenge, "000000").andExpect(status().isBadRequest());
		challenge = challenge(this.admin, "VERIFY");
		verify(challenge, "000000").andExpect(status().isBadRequest());
		verify(challenge, device.code(1)).andExpect(status().isTooManyRequests());
		login(this.admin).andExpect(status().isTooManyRequests());
	}

	@Test
	void oneClientCannotTryManyAccounts() throws Exception {
		RequestPostProcessor client = request -> {
			request.setRemoteAddr("10.9.8.7");
			return request;
		};
		String attempt = "{\"email\":\"%s\",\"password\":\"wrong-password\"}";
		for (int i = 0; i < 40; i++) {
			this.mvc.perform(post("/api/v1/auth/login").with(client)
				.contentType(MediaType.APPLICATION_JSON)
				.content(attempt.formatted(TestFixtures.uniqueEmail()))).andExpect(status().isUnauthorized());
		}
		this.mvc.perform(post("/api/v1/auth/login").with(client)
			.contentType(MediaType.APPLICATION_JSON)
			.content(attempt.formatted(TestFixtures.uniqueEmail()))).andExpect(status().isTooManyRequests());
	}

	@Test
	void recoveryCodeRemovesTheLostDevice() throws Exception {
		Device lost = setUp(this.admin);
		String code = lost.recoveryCodes().get(3).toLowerCase();
		String challenge = read(verify(challenge(this.admin, "VERIFY"), code).andExpect(status().isAccepted())
			.andExpect(cookie().doesNotExist(COOKIE))
			.andExpect(jsonPath("$.step").value("SETUP")), "$.challenge");
		Device next = finishSetup(challenge);
		assertThat(next.secret()).isNotEqualTo(lost.secret());
		// Codes of the lost device and its recovery codes are worthless now.
		challenge = challenge(this.admin, "VERIFY");
		verify(challenge, lost.recoveryCodes().get(4)).andExpect(status().isBadRequest());
		verify(challenge, next.code(1)).andExpect(status().isOk());
	}

	@Test
	void sessionsFromBeforeTheRequirementCannotBeRenewed() throws Exception {
		Device device = setUp(this.admin);
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(device.session().refreshCookie()))
			.andExpect(status().isOk());
		Device other = setUp(this.fixtures.user(Role.HOSPITAL_ADMIN, this.hospital.getId()));
		this.jdbc.update("delete from identity_mfa where user_id = uuid_to_bin(?)", other.userId());
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(other.session().refreshCookie()))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void changedAccountMakesAnOpenChallengeUseless() throws Exception {
		Device device = setUp(this.admin);
		String challenge = challenge(this.admin, "VERIFY");
		this.jdbc.update("update identity_users set token_version = token_version + 1 where id = uuid_to_bin(?)",
				this.admin.getId().toString());
		verify(challenge, device.code(1)).andExpect(status().isUnauthorized());
	}

	@Test
	void colleagueOrPlatformCanResetItButNobodyTheirOwnOrAnotherHospitals() throws Exception {
		Device device = setUp(this.admin);
		Device colleague = setUp(this.fixtures.user(Role.HOSPITAL_ADMIN, this.hospital.getId()));
		Device stranger = setUp(this.fixtures.user(Role.HOSPITAL_ADMIN, this.fixtures.hospital().getId()));
		String path = "/api/v1/staff/" + this.admin.getId() + "/reset-mfa";
		this.fixtures.post(path, device.session(), null).andExpect(status().isForbidden());
		this.fixtures.post(path, stranger.session(), null).andExpect(status().isNotFound());
		this.fixtures.post(path, colleague.session(), null).andExpect(status().isNoContent());
		this.fixtures.get("/api/v1/staff", device.session()).andExpect(status().isUnauthorized());
		challenge(this.admin, "SETUP");

		User root = this.fixtures.platformAdmin();
		Session platform = setUp(root).session();
		reset(platform, root.getEmail()).andExpect(status().isForbidden());
		reset(colleague.session(), this.admin.getEmail()).andExpect(status().isForbidden());
		reset(platform, this.fixtures.user(Role.DOCTOR, this.hospital.getId()).getEmail())
			.andExpect(status().isNotFound());
		reset(platform, stranger.email()).andExpect(status().isNoContent());
	}

	private ResultActions reset(Session session, String email) throws Exception {
		return this.fixtures.post("/api/v1/platform/users/reset-mfa", session, "{\"email\":\"" + email + "\"}");
	}

	private Device setUp(User user) throws Exception {
		Device device = finishSetup(challenge(user, "SETUP"));
		return new Device(user.getId().toString(), user.getEmail(), device.secret(), device.recoveryCodes(),
				device.session(), device.setUpAt());
	}

	private Device finishSetup(String challenge) throws Exception {
		beginSetup(challenge).andExpect(status().isOk());
		String secret = read(beginSetup(challenge), "$.secret"); // the second one counts
		Instant now = Instant.now();
		ResultActions done = confirmSetup(challenge, Totp.codeAt(Totp.fromBase32(secret), now))
			.andExpect(status().isOk());
		return new Device(null, null, secret, read(done, "$.recoveryCodes"), new Session(
				read(done, "$.session.accessToken"), done.andReturn().getResponse().getCookie(COOKIE)), now);
	}

	private String challenge(User user, String step) throws Exception {
		return read(login(user).andExpect(status().isAccepted()).andExpect(jsonPath("$.step").value(step)),
				"$.challenge");
	}

	private ResultActions login(User user) throws Exception {
		return this.fixtures.post("/api/v1/auth/login", null,
				"{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), TestFixtures.PASSWORD));
	}

	private ResultActions beginSetup(String challenge) throws Exception {
		return this.fixtures.post("/api/v1/auth/mfa/setup", null, "{\"challenge\":\"" + challenge + "\"}");
	}

	private ResultActions confirmSetup(String challenge, String code) throws Exception {
		return this.fixtures.post("/api/v1/auth/mfa/setup/confirm", null, body(challenge, code));
	}

	private ResultActions verify(String challenge, String code) throws Exception {
		return this.fixtures.post("/api/v1/auth/mfa/verify", null, body(challenge, code));
	}

	private static String body(String challenge, String code) {
		return "{\"challenge\":\"%s\",\"code\":\"%s\"}".formatted(challenge, code);
	}

	private static <T> T read(ResultActions result, String path) throws Exception {
		return TestFixtures.read(result, path);
	}

	private record Device(String userId, String email, String secret, List<String> recoveryCodes, Session session,
			Instant setUpAt) {

		/** A code of the given number of time steps after the one used for the setup. */
		String code(int steps) {
			return Totp.codeAt(Totp.fromBase32(this.secret), this.setUpAt.plusSeconds(30L * steps));
		}

	}

}
