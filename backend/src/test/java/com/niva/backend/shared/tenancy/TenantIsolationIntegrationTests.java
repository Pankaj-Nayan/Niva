package com.niva.backend.shared.tenancy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.shared.security.JwtClaims;
import com.niva.backend.shared.security.JwtProperties;
import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import com.niva.backend.support.tenancy.TenantProbeRepository;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class TenantIsolationIntegrationTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private TenantProbeRepository probes;

	@Autowired
	private TransactionTemplate transactions;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private JwtProperties jwtProperties;

	@Test
	void tenantDataIsStampedAndVisibleOnlyToItsOwnHospital() throws Exception {
		Hospital hospitalA = this.fixtures.hospital();
		Hospital hospitalB = this.fixtures.hospital();
		Session adminA = this.fixtures.login(this.fixtures.user(Role.HOSPITAL_ADMIN, hospitalA.getId()));
		Session receptionistB = this.fixtures.login(this.fixtures.user(Role.RECEPTIONIST, hospitalB.getId()));
		String labelA = "a-" + UUID.randomUUID();
		String labelB = "b-" + UUID.randomUUID();

		createProbe(adminA, labelA).andExpect(content().string(hospitalA.getId().toString()));
		createProbe(receptionistB, labelB).andExpect(content().string(hospitalB.getId().toString()));

		listProbes(adminA).andExpect(content().json("[\"" + labelA + "\"]", JsonCompareMode.STRICT));
		listProbes(receptionistB).andExpect(content().json("[\"" + labelB + "\"]", JsonCompareMode.STRICT));
	}

	@Test
	void platformScopeSeesAllTenants() throws Exception {
		Hospital hospitalA = this.fixtures.hospital();
		Hospital hospitalB = this.fixtures.hospital();
		String labelA = "pa-" + UUID.randomUUID();
		String labelB = "pb-" + UUID.randomUUID();
		createProbe(this.fixtures.login(this.fixtures.user(Role.DOCTOR, hospitalA.getId())), labelA);
		createProbe(this.fixtures.login(this.fixtures.user(Role.DOCTOR, hospitalB.getId())), labelB);

		String body = listProbes(this.fixtures.login(this.fixtures.platformAdmin())).andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).contains(labelA, labelB);
	}

	@Test
	void withoutTenantScopeTenantDataIsInvisible() throws Exception {
		Session doctor = this.fixtures.login(this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId()));
		createProbe(doctor, "hidden-" + UUID.randomUUID());

		// Background code that forgets to bind a tenant scope must see nothing (fail closed).
		Long visible = this.transactions.execute(status -> this.probes.count());
		assertThat(visible).isZero();
	}

	@Test
	void explicitScopeGivesBackgroundCodeAccessToOneHospital() throws Exception {
		Hospital hospital = this.fixtures.hospital();
		createProbe(this.fixtures.login(this.fixtures.user(Role.DOCTOR, hospital.getId())), "bg-1");

		Long visible = TenantContext.callAs(TenantContext.TenantScope.hospital(hospital.getId()),
				() -> this.transactions.execute(status -> this.probes.count()));
		assertThat(visible).isEqualTo(1);
	}

	@Test
	void tenantRoleTokenWithoutHospitalClaimIsRejected() throws Exception {
		String token = mint(List.of(Role.RECEPTIONIST.name()), null);

		this.mvc.perform(get("/api/test/tenant-probes").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value("Token is not bound to a hospital"));
	}

	@Test
	void methodSecurityEnforcesRoles() throws Exception {
		UUID hospitalId = this.fixtures.hospital().getId();
		Session admin = this.fixtures.login(this.fixtures.user(Role.HOSPITAL_ADMIN, hospitalId));
		Session receptionist = this.fixtures.login(this.fixtures.user(Role.RECEPTIONIST, hospitalId));

		this.mvc.perform(get("/api/test/tenant-probes/admin-only").header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.andExpect(status().isOk());
		this.mvc
			.perform(get("/api/test/tenant-probes/admin-only").header(HttpHeaders.AUTHORIZATION,
					receptionist.bearer()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.detail").value("Access is denied"));
	}

	@Test
	void unauthenticatedRequestsGetProblemDetailsAndBearerChallenge() throws Exception {
		this.mvc.perform(get("/api/test/tenant-probes"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, org.hamcrest.Matchers.startsWith("Bearer")))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(401));
	}

	private org.springframework.test.web.servlet.ResultActions createProbe(Session session, String label)
			throws Exception {
		return this.mvc
			.perform(post("/api/test/tenant-probes").header(HttpHeaders.AUTHORIZATION, session.bearer())
				.contentType(MediaType.TEXT_PLAIN)
				.content(label))
			.andExpect(status().isOk());
	}

	private org.springframework.test.web.servlet.ResultActions listProbes(Session session) throws Exception {
		return this.mvc.perform(get("/api/test/tenant-probes").header(HttpHeaders.AUTHORIZATION, session.bearer()))
			.andExpect(status().isOk());
	}

	private String mint(List<String> roles, String hospitalId) {
		Instant now = Instant.now();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
			.issuer(this.jwtProperties.issuer())
			.audience(List.of(this.jwtProperties.audience()))
			.subject(this.fixtures.user(Role.RECEPTIONIST, this.fixtures.hospital().getId()).getId().toString())
			.issuedAt(now)
			.expiresAt(now.plusSeconds(60))
			.claim(JwtClaims.ROLES, roles)
			.claim(JwtClaims.VERSION, 0);
		if (hospitalId != null) {
			claims.claim(JwtClaims.HOSPITAL_ID, hospitalId);
		}
		return this.jwtEncoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims.build()))
			.getTokenValue();
	}

}
