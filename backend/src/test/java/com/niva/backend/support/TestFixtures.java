package com.niva.backend.support;

import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.hospital.domain.HospitalRepository;
import com.niva.backend.identity.application.UserAccountService;
import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.security.Role;
import jakarta.servlet.http.Cookie;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Creates hospitals and accounts directly (there is no public registration) and logs in. */
@TestComponent
public class TestFixtures {

	public static final String PASSWORD = "correct-horse-battery";

	private final HospitalRepository hospitals;

	private final UserAccountService accounts;

	private final MockMvc mvc;

	TestFixtures(HospitalRepository hospitals, UserAccountService accounts, MockMvc mvc) {
		this.hospitals = hospitals;
		this.accounts = accounts;
		this.mvc = mvc;
	}

	public Hospital hospital() {
		String code = "h-" + UUID.randomUUID().toString().substring(0, 8);
		return this.hospitals.save(Hospital.create(code, "Hospital " + code, ZoneId.of("Asia/Kolkata"), Instant.now()));
	}

	public User user(Role role, UUID hospitalId) {
		return this.accounts.createAccount(uniqueEmail(), PASSWORD, role.name() + " user", role, hospitalId);
	}

	public User platformAdmin() {
		return user(Role.PLATFORM_ADMIN, null);
	}

	public Session login(User user) throws Exception {
		MvcResult result = this.mvc
			.perform(MockMvcRequestBuilders.post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
					{"email":"%s","password":"%s"}""".formatted(user.getEmail(), PASSWORD)))
			.andExpect(status().isOk())
			.andReturn();
		String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
		return new Session(accessToken, result.getResponse().getCookie("niva_refresh"));
	}

	/** A new account with the role, logged in. */
	public Session sessionOf(Role role, UUID hospitalId) throws Exception {
		return login(user(role, hospitalId));
	}

	/** Sends a JSON request, authenticated unless {@code session} is null. */
	public ResultActions call(HttpMethod method, String path, Session session, String json) throws Exception {
		MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, URI.create(path));
		if (session != null) {
			request.header(HttpHeaders.AUTHORIZATION, session.bearer());
		}
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return this.mvc.perform(request);
	}

	public ResultActions get(String path, Session session) throws Exception {
		return call(HttpMethod.GET, path, session, null);
	}

	public ResultActions post(String path, Session session, String json) throws Exception {
		return call(HttpMethod.POST, path, session, json);
	}

	/** Reads one value from a JSON response body. */
	public static <T> T read(ResultActions result, String jsonPath) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), jsonPath);
	}

	public static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}

	public record Session(String accessToken, Cookie refreshCookie) {

		public String bearer() {
			return "Bearer " + this.accessToken;
		}

	}

}
