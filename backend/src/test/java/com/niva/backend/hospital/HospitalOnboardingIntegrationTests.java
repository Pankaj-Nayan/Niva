package com.niva.backend.hospital;

import java.util.UUID;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.hospital.domain.HospitalRepository;
import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class HospitalOnboardingIntegrationTests {

	private static final String HOSPITALS = "/api/v1/platform/hospitals";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private HospitalRepository hospitals;

	@Test
	void platformAdminOnboardsHospitalWithFirstAdminInvite() throws Exception {
		Session platform = this.fixtures.login(this.fixtures.platformAdmin());
		String slug = slug();
		String adminEmail = TestFixtures.uniqueEmail();

		ResultActions created = create(platform, slug, adminEmail).andExpect(status().isCreated())
			.andExpect(jsonPath("$.slug").value(slug))
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.timeZone").value("Asia/Kolkata"));
		String id = TestFixtures.read(created, "$.id");

		this.fixtures.get(HOSPITALS + "/" + id + "/admin-invites", platform)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].email").value(adminEmail))
			.andExpect(jsonPath("$[0].role").value("HOSPITAL_ADMIN"))
			.andExpect(jsonPath("$[0].status").value("PENDING"))
			.andExpect(jsonPath("$[0].tokenHash").doesNotExist());
		this.fixtures.get(HOSPITALS + "?size=100", platform)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[?(@.id == '" + id + "')]").exists());
	}

	@Test
	void slugMustBeUniqueAndValid() throws Exception {
		Session platform = this.fixtures.login(this.fixtures.platformAdmin());
		String slug = slug();
		create(platform, slug, TestFixtures.uniqueEmail()).andExpect(status().isCreated());
		create(platform, slug, TestFixtures.uniqueEmail()).andExpect(status().isConflict());
		create(platform, "Not A Slug", TestFixtures.uniqueEmail()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.slug").exists());
	}

	@Test
	void hospitalIsNotCreatedWhenTheAdminEmailIsTaken() throws Exception {
		Session platform = this.fixtures.login(this.fixtures.platformAdmin());
		User existing = this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId());
		String slug = slug();

		create(platform, slug, existing.getEmail()).andExpect(status().isConflict());
		assertThat(this.hospitals.existsByCode(slug)).isFalse();
	}

	@ParameterizedTest
	@EnumSource(value = Role.class, names = "PLATFORM_ADMIN", mode = EnumSource.Mode.EXCLUDE)
	void tenantRolesCannotManageHospitals(Role role) throws Exception {
		Hospital own = this.fixtures.hospital();
		Session session = this.fixtures.sessionOf(role, own.getId());

		this.fixtures.get(HOSPITALS, session).andExpect(status().isForbidden());
		create(session, slug(), TestFixtures.uniqueEmail()).andExpect(status().isForbidden());
		changeStatus(session, own.getId(), "SUSPENDED").andExpect(status().isForbidden());
		this.fixtures.get(HOSPITALS + "/" + own.getId() + "/admin-invites", session)
			.andExpect(status().isForbidden());
	}

	@Test
	void suspendedHospitalBlocksLoginAndRefreshUntilReactivated() throws Exception {
		Session platform = this.fixtures.login(this.fixtures.platformAdmin());
		Hospital hospital = this.fixtures.hospital();
		User doctor = this.fixtures.user(Role.DOCTOR, hospital.getId());
		Session session = this.fixtures.login(doctor);
		Session elsewhere = this.fixtures.sessionOf(Role.DOCTOR, this.fixtures.hospital().getId());

		changeStatus(platform, hospital.getId(), "SUSPENDED").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUSPENDED"));

		// The access token had almost 15 minutes left.
		this.fixtures.get("/api/v1/users/me", session).andExpect(status().isUnauthorized());
		this.fixtures.get("/api/v1/users/me", elsewhere).andExpect(status().isOk());
		login(doctor, TestFixtures.PASSWORD).andExpect(status().isForbidden());
		login(doctor, "wrong-password").andExpect(status().isUnauthorized()); // suspension is not disclosed
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(session.refreshCookie()))
			.andExpect(status().isUnauthorized());

		changeStatus(platform, hospital.getId(), "ACTIVE").andExpect(status().isOk());
		login(doctor, TestFixtures.PASSWORD).andExpect(status().isOk());
	}

	private ResultActions create(Session session, String slug, String adminEmail) throws Exception {
		return this.fixtures.post(HOSPITALS, session, """
				{"name":"City General","slug":"%s","contactEmail":"office@example.com","adminEmail":"%s"}"""
			.formatted(slug, adminEmail));
	}

	private ResultActions changeStatus(Session session, UUID hospitalId, String status) throws Exception {
		return this.fixtures.call(HttpMethod.PATCH, HOSPITALS + "/" + hospitalId + "/status", session,
				"{\"status\":\"" + status + "\"}");
	}

	private ResultActions login(User user, String password) throws Exception {
		return this.mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), password)));
	}

	private static String slug() {
		return "city-" + UUID.randomUUID().toString().substring(0, 8);
	}

}
