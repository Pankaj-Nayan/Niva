package com.niva.backend.identity;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.Base64;

import com.jayway.jsonpath.JsonPath;
import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class AuthFlowIntegrationTests {

	private static final String COOKIE = "niva_refresh";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Test
	void loginReturnsAccessTokenWithTenantClaimsAndHttpOnlyRefreshCookie() throws Exception {
		Hospital hospital = this.fixtures.hospital();
		User doctor = this.fixtures.user(Role.DOCTOR, hospital.getId());

		MvcResult result = login(doctor.getEmail(), TestFixtures.PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.tokenType").value("Bearer"))
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andExpect(jsonPath("$.user.role").value("DOCTOR"))
			.andExpect(jsonPath("$.user.hospitalId").value(hospital.getId().toString()))
			.andExpect(cookie().httpOnly(COOKIE, true))
			.andExpect(cookie().path(COOKIE, "/api/v1/auth"))
			.andExpect(cookie().sameSite(COOKIE, "Strict"))
			.andReturn();

		String claims = jwtPayload(result);
		assertThat(claims).contains("\"hospital_id\":\"" + hospital.getId() + "\"").contains("\"roles\":[\"DOCTOR\"]");
	}

	@Test
	void platformAdminTokenHasNoHospital() throws Exception {
		User admin = this.fixtures.platformAdmin();
		MvcResult result = login(admin.getEmail(), TestFixtures.PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.user.hospitalId").doesNotExist())
			.andReturn();
		assertThat(jwtPayload(result)).doesNotContain("hospital_id").contains("PLATFORM_ADMIN");
	}

	@Test
	void accessTokenAuthenticatesProtectedEndpoints() throws Exception {
		User receptionist = this.fixtures.user(Role.RECEPTIONIST, this.fixtures.hospital().getId());
		Session session = this.fixtures.login(receptionist);

		this.mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, session.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(receptionist.getEmail()));
		this.mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
		this.mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void thereIsNoPublicSelfRegistration() throws Exception {
		this.mvc
			.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","displayName":"x"}""".formatted(TestFixtures.uniqueEmail(),
						TestFixtures.PASSWORD)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void loginIsCaseInsensitiveOnEmail() throws Exception {
		User user = this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId());
		login(user.getEmail().toUpperCase(), TestFixtures.PASSWORD).andExpect(status().isOk());
	}

	@Test
	void invalidLoginRequestReturnsFieldErrors() throws Exception {
		login("not-an-email", "").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.email").exists())
			.andExpect(jsonPath("$.errors.password").exists());
	}

	@Test
	void wrongPasswordAndUnknownEmailFailIdentically() throws Exception {
		User user = this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId());
		login(user.getEmail(), "wrong-password").andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value("Invalid email or password"));
		login(TestFixtures.uniqueEmail(), TestFixtures.PASSWORD).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value("Invalid email or password"));
	}

	@Test
	void parallelGuessesCannotGetPastTheLimit() throws Exception {
		User user = this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId());
		Callable<Integer> guess = () -> login(user.getEmail(), "wrong-password").andReturn().getResponse().getStatus();
		try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
			List<Integer> results = executor.invokeAll(Collections.nCopies(12, guess))
				.stream()
				.map(Future::resultNow)
				.toList();
			assertThat(results).filteredOn(status -> status == 401).hasSize(5);
			assertThat(results).filteredOn(status -> status == 429).hasSize(7);
		}
		// The refused ones don't count for the client, which others may share.
		login(this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId()).getEmail(), TestFixtures.PASSWORD)
			.andExpect(status().isOk());
	}

	@Test
	void responsesCarrySecurityHeaders() throws Exception {
		for (String path : List.of("/api/v1/users/me", "/api/v1/ai-tools/hospital", "/actuator/health")) {
			this.mvc.perform(get(path).secure(true))
				.andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("X-Frame-Options", "DENY"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"))
				.andExpect(header().exists("Strict-Transport-Security"));
		}
	}

	@Test
	void repeatedFailedLoginsAreThrottled() throws Exception {
		User user = this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId());
		for (int i = 0; i < 5; i++) {
			login(user.getEmail(), "wrong-password").andExpect(status().isUnauthorized());
		}
		login(user.getEmail(), TestFixtures.PASSWORD).andExpect(status().isTooManyRequests());
	}

	@Test
	void changedPasswordEndsAllOtherSessions() throws Exception {
		User user = this.fixtures.user(Role.RECEPTIONIST, this.fixtures.hospital().getId());
		Session other = this.fixtures.login(user);
		Session own = this.fixtures.login(user);
		changePassword(null, TestFixtures.PASSWORD, "a-new-password").andExpect(status().isUnauthorized());
		changePassword(own, "wrong-password", "a-new-password").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("The current password is wrong"));
		changePassword(own, TestFixtures.PASSWORD, "short").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.newPassword").exists());
		changePassword(own, TestFixtures.PASSWORD, TestFixtures.PASSWORD).andExpect(status().isBadRequest());

		MvcResult changed = changePassword(own, TestFixtures.PASSWORD, "a-new-password").andExpect(status().isOk())
			.andExpect(cookie().httpOnly(COOKIE, true))
			.andReturn();

		for (Session old : new Session[] { other, own }) {
			this.fixtures.get("/api/v1/users/me", old).andExpect(status().isUnauthorized());
			this.mvc.perform(post("/api/v1/auth/refresh").cookie(old.refreshCookie()))
				.andExpect(status().isUnauthorized());
		}
		String token = JsonPath.read(changed.getResponse().getContentAsString(), "$.accessToken");
		this.fixtures.get("/api/v1/users/me", new Session(token, null)).andExpect(status().isOk());
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(changed.getResponse().getCookie(COOKIE)))
			.andExpect(status().isOk());
		login(user.getEmail(), TestFixtures.PASSWORD).andExpect(status().isUnauthorized());
		login(user.getEmail(), "a-new-password").andExpect(status().isOk());
	}

	@Test
	void currentPasswordCannotBeGuessedWithAStolenSession() throws Exception {
		Session session = this.fixtures
			.login(this.fixtures.user(Role.RECEPTIONIST, this.fixtures.hospital().getId()));
		for (int i = 0; i < 5; i++) {
			changePassword(session, "wrong-password", "a-new-password").andExpect(status().isBadRequest());
		}
		changePassword(session, TestFixtures.PASSWORD, "a-new-password").andExpect(status().isTooManyRequests());
	}

	private ResultActions changePassword(Session session, String current, String next) throws Exception {
		return this.fixtures.post("/api/v1/auth/password", session,
				"{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next));
	}

	@Test
	void refreshRotatesTokenAndReuseRevokesTheWholeFamily() throws Exception {
		Cookie first = this.fixtures.login(this.fixtures.platformAdmin()).refreshCookie();

		MvcResult rotated = this.mvc.perform(post("/api/v1/auth/refresh").cookie(first))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andReturn();
		Cookie second = rotated.getResponse().getCookie(COOKIE);
		assertThat(second).isNotNull();
		assertThat(second.getValue()).isNotEqualTo(first.getValue());

		// Replaying the old token is treated as theft: it fails and kills the newer token too.
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(first)).andExpect(status().isUnauthorized());
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(second)).andExpect(status().isUnauthorized());
	}

	@Test
	void refreshWithoutCookieIsUnauthorized() throws Exception {
		this.mvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isUnauthorized());
	}

	@Test
	void logoutRevokesSessionAndClearsCookie() throws Exception {
		Cookie refresh = this.fixtures.login(this.fixtures.platformAdmin()).refreshCookie();

		this.mvc.perform(post("/api/v1/auth/logout").cookie(refresh))
			.andExpect(status().isNoContent())
			.andExpect(cookie().maxAge(COOKIE, 0));
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(refresh)).andExpect(status().isUnauthorized());
	}

	@Test
	void jwksExposesOnlyThePublicKey() throws Exception {
		this.mvc.perform(get("/.well-known/jwks.json"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.keys[0].kty").value("RSA"))
			.andExpect(jsonPath("$.keys[0].alg").value("RS256"))
			.andExpect(jsonPath("$.keys[0].kid").isNotEmpty())
			.andExpect(jsonPath("$.keys[0].d").doesNotExist());
	}

	private ResultActions login(String email, String password) throws Exception {
		return this.mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"%s"}""".formatted(email, password)));
	}

	private static String jwtPayload(MvcResult result) throws Exception {
		String token = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
		return new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
	}

}
