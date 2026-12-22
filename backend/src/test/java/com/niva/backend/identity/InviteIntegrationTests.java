package com.niva.backend.identity;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class InviteIntegrationTests {

	private static final String INVITES = "/api/v1/invites";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private InviteTokens inviteTokens;

	@Autowired
	private UserRepository users;

	@Autowired
	private JdbcTemplate jdbc;

	private Hospital hospital;

	private Session admin;

	/** Each test accepts from its own address, so the per-IP limit doesn't couple tests. */
	private final String clientIp = "test-" + UUID.randomUUID();

	@BeforeEach
	void setUp() throws Exception {
		this.hospital = this.fixtures.hospital();
		this.admin = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.hospital.getId());
	}

	@Test
	void acceptingCreatesAnAccountInTheInvitingHospitalOnce() throws Exception {
		String email = TestFixtures.uniqueEmail();
		String id = invite(email, "DOCTOR");
		String token = issueToken(this.hospital, id);

		accept(token).andExpect(status().isCreated())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.role").value("DOCTOR"))
			.andExpect(jsonPath("$.hospitalId").value(this.hospital.getId().toString()));

		User user = this.users.findByEmail(email).orElseThrow();
		this.fixtures.get("/api/v1/users/me", this.fixtures.login(user)).andExpect(status().isOk());
		accept(token).andExpect(status().isBadRequest()); // single use
		assertThat(statusOf(id)).isEqualTo("ACCEPTED");
		assertThat(yieldsNoMoreTokens(id)).isTrue();
	}

	@Test
	void onlyTheTokenHashIsStored() throws Exception {
		String id = invite(TestFixtures.uniqueEmail(), "RECEPTIONIST");
		String token = issueToken(this.hospital, id);
		String stored = this.jdbc.queryForObject("select token_hash from identity_invites where id = uuid_to_bin(?)",
				String.class, id);
		assertThat(stored).hasSize(64).isNotEqualTo(token);
	}

	@Test
	void expiredInviteCannotBeAcceptedUntilResent() throws Exception {
		String id = invite(TestFixtures.uniqueEmail(), "RECEPTIONIST");
		String token = issueToken(this.hospital, id);
		this.jdbc.update("update identity_invites set expires_at = ? where id = uuid_to_bin(?)",
				Timestamp.from(Instant.now().minusSeconds(86_400)), id);

		accept(token).andExpect(status().isBadRequest());
		assertThat(statusOf(id)).isEqualTo("EXPIRED");

		this.fixtures.post(INVITES + "/" + id + "/resend", this.admin, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PENDING"));
		accept(token).andExpect(status().isBadRequest()); // the old link stays dead
		accept(issueToken(this.hospital, id)).andExpect(status().isCreated());
	}

	@Test
	void revokedInviteCannotBeAcceptedOrResent() throws Exception {
		String id = invite(TestFixtures.uniqueEmail(), "RECEPTIONIST");
		String token = issueToken(this.hospital, id);

		this.fixtures.post(INVITES + "/" + id + "/revoke", this.admin, null).andExpect(status().isOk());

		accept(token).andExpect(status().isBadRequest());
		this.fixtures.post(INVITES + "/" + id + "/resend", this.admin, null).andExpect(status().isConflict());
	}

	@ParameterizedTest
	@ValueSource(strings = { "PLATFORM_ADMIN", "HOSPITAL_ADMIN" })
	void hospitalAdminCannotInviteAdministrators(String role) throws Exception {
		this.fixtures.post(INVITES, this.admin, body(TestFixtures.uniqueEmail(), role))
			.andExpect(status().isForbidden());
	}

	@Test
	void otherRolesCannotInviteOrManageStaff() throws Exception {
		for (Role role : new Role[] { Role.DOCTOR, Role.RECEPTIONIST }) {
			Session session = this.fixtures.sessionOf(role, this.hospital.getId());
			this.fixtures.post(INVITES, session, body(TestFixtures.uniqueEmail(), "DOCTOR"))
				.andExpect(status().isForbidden());
			this.fixtures.get(INVITES, session).andExpect(status().isForbidden());
			this.fixtures.get("/api/v1/staff", session).andExpect(status().isForbidden());
		}
	}

	@Test
	void anotherHospitalCannotSeeOrManageInvitesAndStaff() throws Exception {
		String id = invite(TestFixtures.uniqueEmail(), "DOCTOR");
		User doctor = this.fixtures.user(Role.DOCTOR, this.hospital.getId());
		Hospital other = this.fixtures.hospital();
		Session otherAdmin = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, other.getId());

		this.fixtures.get(INVITES, otherAdmin).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.post(INVITES + "/" + id + "/revoke", otherAdmin, null).andExpect(status().isNotFound());
		this.fixtures.post(INVITES + "/" + id + "/resend", otherAdmin, null).andExpect(status().isNotFound());
		this.fixtures.get("/api/v1/staff", otherAdmin).andExpect(jsonPath("$.length()").value(1));
		this.fixtures.post("/api/v1/staff/" + doctor.getId() + "/deactivate", otherAdmin, null)
			.andExpect(status().isNotFound());
		assertThat(TenantContext.callAs(TenantScope.hospital(other.getId()),
				() -> this.inviteTokens.issue(UUID.fromString(id))))
			.isEmpty();
	}

	@Test
	void hospitalInTheRequestBodyIsIgnored() throws Exception {
		Hospital other = this.fixtures.hospital();
		String email = TestFixtures.uniqueEmail();
		ResultActions created = this.fixtures.post(INVITES, this.admin,
				"{\"email\":\"%s\",\"role\":\"DOCTOR\",\"hospitalId\":\"%s\"}".formatted(email, other.getId()));
		created.andExpect(status().isCreated());

		accept(issueToken(this.hospital, TestFixtures.read(created, "$.id")))
			.andExpect(jsonPath("$.hospitalId").value(this.hospital.getId().toString()));
	}

	@Test
	void duplicatePendingInviteAndExistingAccountAreRejected() throws Exception {
		String email = TestFixtures.uniqueEmail();
		invite(email, "DOCTOR");
		this.fixtures.post(INVITES, this.admin, body(email, "DOCTOR")).andExpect(status().isConflict());
		User existing = this.fixtures.user(Role.DOCTOR, this.hospital.getId());
		this.fixtures.post(INVITES, this.admin, body(existing.getEmail(), "DOCTOR")).andExpect(status().isConflict());
	}

	@Test
	void suspendedHospitalInviteCannotBeAccepted() throws Exception {
		String token = issueToken(this.hospital, invite(TestFixtures.uniqueEmail(), "DOCTOR"));
		this.jdbc.update("update hospitals set status = 'SUSPENDED' where id = uuid_to_bin(?)",
				this.hospital.getId().toString());
		accept(token).andExpect(status().isForbidden());
	}

	@Test
	void acceptIsRateLimitedPerClient() throws Exception {
		for (int i = 0; i < 10; i++) {
			accept("guess-" + i).andExpect(status().isBadRequest());
		}
		accept("guess-11").andExpect(status().isTooManyRequests());
	}

	@Test
	void deactivatedStaffCannotLogInOrRefreshAndCanBeReactivated() throws Exception {
		User doctor = this.fixtures.user(Role.DOCTOR, this.hospital.getId());
		Session session = this.fixtures.login(doctor);

		this.fixtures.post("/api/v1/staff/" + doctor.getId() + "/deactivate", this.admin, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISABLED"));

		// The access token had almost 15 minutes left.
		this.fixtures.get("/api/v1/users/me", session)
			.andExpect(status().isUnauthorized())
			.andExpect(header().exists("WWW-Authenticate"));
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(session.refreshCookie()))
			.andExpect(status().isUnauthorized());
		this.fixtures.post("/api/v1/auth/login", null,
				"{\"email\":\"%s\",\"password\":\"%s\"}".formatted(doctor.getEmail(), TestFixtures.PASSWORD))
			.andExpect(status().isUnauthorized());

		this.fixtures.post("/api/v1/staff/" + doctor.getId() + "/reactivate", this.admin, null)
			.andExpect(status().isOk());
		this.fixtures.get("/api/v1/users/me", session).andExpect(status().isUnauthorized()); // stays revoked
		this.fixtures.get("/api/v1/users/me", this.fixtures.login(doctor)).andExpect(status().isOk());
		this.fixtures.get("/api/v1/invites", this.admin).andExpect(status().isOk()); // nobody else is affected
	}

	@Test
	void hospitalAdminAccountsCannotBeDeactivatedByHospitalAdmins() throws Exception {
		User otherAdmin = this.fixtures.user(Role.HOSPITAL_ADMIN, this.hospital.getId());
		this.fixtures.post("/api/v1/staff/" + otherAdmin.getId() + "/deactivate", this.admin, null)
			.andExpect(status().isForbidden());
	}

	private String invite(String email, String role) throws Exception {
		return TestFixtures.read(
				this.fixtures.post(INVITES, this.admin, body(email, role)).andExpect(status().isCreated()), "$.id");
	}

	private static String body(String email, String role) {
		return "{\"email\":\"%s\",\"role\":\"%s\"}".formatted(email, role);
	}

	private String issueToken(Hospital hospital, String inviteId) {
		return TenantContext
			.callAs(TenantScope.hospital(hospital.getId()), () -> this.inviteTokens.issue(UUID.fromString(inviteId)))
			.orElseThrow();
	}

	/** A used invite no longer yields tokens. */
	private boolean yieldsNoMoreTokens(String inviteId) {
		return TenantContext
			.callAs(TenantScope.hospital(this.hospital.getId()),
					() -> this.inviteTokens.issue(UUID.fromString(inviteId)))
			.isEmpty();
	}

	private String statusOf(String inviteId) throws Exception {
		List<String> found = TestFixtures.read(this.fixtures.get(INVITES, this.admin),
				"$[?(@.id == '" + inviteId + "')].status");
		return found.getFirst();
	}

	private ResultActions accept(String token) throws Exception {
		return this.mvc.perform(post(INVITES + "/accept").with(request -> {
			request.setRemoteAddr(this.clientIp);
			return request;
		}).contentType(MediaType.APPLICATION_JSON).content("""
				{"token":"%s","displayName":"New Person","password":"%s"}""".formatted(token, TestFixtures.PASSWORD)));
	}

}
