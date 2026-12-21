package com.niva.backend.support;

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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
			.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
					{"email":"%s","password":"%s"}""".formatted(user.getEmail(), PASSWORD)))
			.andExpect(status().isOk())
			.andReturn();
		String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
		return new Session(accessToken, result.getResponse().getCookie("niva_refresh"));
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
