package com.niva.backend.identity;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.niva.backend.support.IntegrationTest;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class AuthFlowIntegrationTests {

	private static final String COOKIE = "niva_refresh";

	private static final String PASSWORD = "correct-horse-battery";

	@Autowired
	private MockMvc mvc;

	@Test
	void registerReturnsAccessTokenAndHttpOnlyRefreshCookie() throws Exception {
		String email = uniqueEmail();
		register(email, PASSWORD).andExpect(status().isCreated())
			.andExpect(jsonPath("$.tokenType").value("Bearer"))
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andExpect(jsonPath("$.user.email").value(email))
			.andExpect(jsonPath("$.user.role").value("USER"))
			.andExpect(cookie().httpOnly(COOKIE, true))
			.andExpect(cookie().path(COOKIE, "/api/v1/auth"))
			.andExpect(cookie().sameSite(COOKIE, "Strict"));
	}

	@Test
	void accessTokenAuthenticatesProtectedEndpoints() throws Exception {
		String email = uniqueEmail();
		String accessToken = accessToken(register(email, PASSWORD).andReturn());

		this.mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(email));
		this.mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
		this.mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void emailIsNormalizedAndDuplicatesRejected() throws Exception {
		String email = uniqueEmail();
		register(email, PASSWORD).andExpect(status().isCreated());
		register(email.toUpperCase(), PASSWORD).andExpect(status().isConflict());
	}

	@Test
	void invalidRegistrationReturnsFieldErrors() throws Exception {
		register("not-an-email", "short").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.email").exists())
			.andExpect(jsonPath("$.errors.password").exists());
	}

	@Test
	void loginWithCorrectAndWrongPassword() throws Exception {
		String email = uniqueEmail();
		register(email, PASSWORD).andExpect(status().isCreated());

		login(email, PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
		login(email, "wrong-password").andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value("Invalid email or password"));
		login(uniqueEmail(), PASSWORD).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value("Invalid email or password"));
	}

	@Test
	void repeatedFailedLoginsAreThrottled() throws Exception {
		String email = uniqueEmail();
		register(email, PASSWORD).andExpect(status().isCreated());
		for (int i = 0; i < 5; i++) {
			login(email, "wrong-password").andExpect(status().isUnauthorized());
		}
		login(email, PASSWORD).andExpect(status().isTooManyRequests());
	}

	@Test
	void refreshRotatesTokenAndReuseRevokesTheWholeFamily() throws Exception {
		Cookie first = refreshCookie(register(uniqueEmail(), PASSWORD).andReturn());

		MvcResult rotated = this.mvc.perform(post("/api/v1/auth/refresh").cookie(first))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andReturn();
		Cookie second = refreshCookie(rotated);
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
		Cookie refresh = refreshCookie(register(uniqueEmail(), PASSWORD).andReturn());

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

	private ResultActions register(String email, String password) throws Exception {
		return this.mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"%s","displayName":"Test User"}""".formatted(email, password)));
	}

	private ResultActions login(String email, String password) throws Exception {
		return this.mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"%s"}""".formatted(email, password)));
	}

	private static String accessToken(MvcResult result) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
	}

	private static Cookie refreshCookie(MvcResult result) {
		Cookie cookie = result.getResponse().getCookie(COOKIE);
		assertThat(cookie).isNotNull();
		return cookie;
	}

	private static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}

}
