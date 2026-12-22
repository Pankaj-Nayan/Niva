package com.niva.backend.receptionist;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.security.JwtClaims;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.security.ServiceTokens;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class AiToolsIntegrationTests {

	private static final String TOOLS = "/api/v1/ai-tools";

	private static final String PHONE = "9876543210"; // the clinic's patient

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private ServiceTokenIssuer tokens;

	@Autowired
	private JwtEncoder encoder;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	@Autowired
	private ReceptionistChat chat;

	private UUID sessionId;

	private Session service;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		UUID user = this.fixtures.user(Role.RECEPTIONIST, this.clinic.hospital().getId()).getId();
		this.sessionId = TenantContext.callAs(TenantScope.hospital(this.clinic.hospital().getId()),
				() -> this.chat.start(user, Language.ENGLISH).getId());
		this.service = session(this.tokens.toolToken(this.clinic.hospital().getId(), this.sessionId));
	}

	@Test
	void bookingFlowIsAuditedWithMaskedArguments() throws Exception {
		this.fixtures.get(TOOLS + "/hospital", this.service)
			.andExpect(jsonPath("$.name").value(this.clinic.hospital().getName()));
		this.fixtures.get(TOOLS + "/departments?query=cardio", this.service)
			.andExpect(jsonPath("$[0].id").value(this.clinic.departmentId().toString()));
		this.fixtures.get(TOOLS + "/doctors?query=rao", this.service)
			.andExpect(jsonPath("$[0].id").value(this.clinic.doctorId().toString()));
		LocalDate day = LocalDate.now(this.clinic.hospital().zoneId()).plusDays(2);
		String startAt = TestFixtures.read(this.fixtures
			.get(TOOLS + "/doctors/" + this.clinic.doctorId() + "/slots?from=" + day + "&to=" + day, this.service)
			.andExpect(jsonPath("$[0].localStart").value(day + "T09:00:00")), "$[0].startAt");
		String patientId = TestFixtures.read(this.fixtures
			.post(TOOLS + "/patients/find-or-create", this.service,
					"{\"fullName\":\"Ravi Kumar\",\"phone\":\"9123456789\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.created").value(true)), "$.id");

		String key = UUID.randomUUID().toString();
		String id = TestFixtures.read(book(patientId, startAt, key).andExpect(status().isCreated())
			.andExpect(jsonPath("$.doctorName").value("Dr. Rao")), "$.id");
		book(patientId, startAt, key).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
		this.fixtures.get("/api/v1/appointments/" + id, this.clinic.receptionist())
			.andExpect(jsonPath("$.source").value("AI_RECEPTIONIST"));

		List<String> arguments = this.jdbc.queryForList(
				"select concat(tool, arguments, result) from ai_audit_log where session_id = uuid_to_bin(?)",
				String.class, this.sessionId.toString());
		assertThat(arguments).hasSize(7)
			.noneMatch(entry -> entry.contains("Ravi") || entry.contains("9123456789"))
			.anyMatch(entry -> entry.contains("***6789"));
		this.fixtures.get("/api/v1/receptionist/audit?sessionId=" + this.sessionId, this.clinic.admin())
			.andExpect(jsonPath("$.totalItems").value(7))
			.andExpect(jsonPath("$.items[0].tool").value("book_appointment"))
			.andExpect(jsonPath("$.items[0].principal").value("ai-receptionist"))
			.andExpect(jsonPath("$.items[0].outcome").value("SUCCESS"))
			.andExpect(jsonPath("$.items[0].correlationId").isNotEmpty());
	}

	@Test
	void changingAnAppointmentNeedsThePhoneItWasBookedWith() throws Exception {
		String id = TestFixtures.read(book(this.clinic.patientId().toString(),
				this.clinic.slot(2, "10:00").toString(), "k-" + this.sessionId), "$.id");
		String path = TOOLS + "/appointments/" + id;
		String newTime = this.clinic.slot(2, "11:00").toString();

		this.fixtures.post(TOOLS + "/appointments/search", this.service, "{\"phone\":\"" + PHONE + "\"}")
			.andExpect(jsonPath("$[0].id").value(id));
		this.fixtures.post(path + "/cancel", this.service, "{\"phone\":\"9000000001\"}")
			.andExpect(status().isNotFound());
		this.fixtures.post(path + "/reschedule", this.service,
				"{\"phone\":\"9000000001\",\"startAt\":\"" + newTime + "\"}")
			.andExpect(status().isNotFound());
		this.fixtures.post(path + "/reschedule", this.service,
				"{\"phone\":\"" + PHONE + "\",\"startAt\":\"" + newTime + "\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.startAt").value(newTime));
		this.fixtures.post(path + "/cancel", this.service, "{\"phone\":\"" + PHONE + "\"}")
			.andExpect(jsonPath("$.status").value("CANCELLED"));
		// Both are repeated when an answer got lost, and must give the same result.
		this.fixtures.post(path + "/cancel", this.service, "{\"phone\":\"" + PHONE + "\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"));

		assertThat(this.jdbc.queryForObject("select count(*) from ai_audit_log where session_id = uuid_to_bin(?) "
				+ "and outcome = 'REJECTED'", Integer.class, this.sessionId.toString()))
			.isEqualTo(2);
	}

	@Test
	void onlyServiceTokensAreAcceptedAndOnlyHere() throws Exception {
		this.fixtures.get(TOOLS + "/hospital", null).andExpect(status().isUnauthorized());
		for (Session user : List.of(this.clinic.admin(), this.clinic.receptionist(), this.clinic.doctor(),
				this.fixtures.login(this.fixtures.platformAdmin()))) {
			this.fixtures.get(TOOLS + "/hospital", user).andExpect(status().isUnauthorized());
		}
		this.fixtures.get("/api/v1/appointments/" + UUID.randomUUID(), this.service)
			.andExpect(status().isUnauthorized());
		// The token the backend uses to call the AI service opens neither API.
		Session chat = session(this.tokens.chatToken(this.clinic.hospital().getId(), this.sessionId));
		this.fixtures.get(TOOLS + "/hospital", chat).andExpect(status().isUnauthorized());
		this.fixtures.get("/api/v1/doctors", chat).andExpect(status().isUnauthorized());
	}

	@Test
	void tokenNeedsScopeHospitalAndValidity() throws Exception {
		Instant now = Instant.now();
		String hospitalId = this.clinic.hospital().getId().toString();
		this.fixtures.get(TOOLS + "/hospital", mint("other", hospitalId, now)).andExpect(status().isForbidden());
		this.fixtures.get(TOOLS + "/hospital", mint("ai-tools", null, now)).andExpect(status().isForbidden());
		this.fixtures.get(TOOLS + "/hospital", mint("ai-tools", hospitalId, now.minusSeconds(3600)))
			.andExpect(status().isUnauthorized());
		this.fixtures.get(TOOLS + "/hospital", mint("ai-tools", hospitalId, now)).andExpect(status().isOk());
	}

	@Test
	void toolsAreConfinedToTheHospitalOfTheToken() throws Exception {
		Clinic other = this.fixtures.clinic();
		String foreignAppointment = TestFixtures.read(this.fixtures.post("/api/v1/appointments", other.receptionist(),
				"{\"patientId\":\"%s\",\"doctorId\":\"%s\",\"startAt\":\"%s\"}".formatted(other.patientId(),
						other.doctorId(), other.slot(2, "10:00"))),
				"$.id");

		this.fixtures.get(TOOLS + "/doctors", this.service).andExpect(jsonPath("$.length()").value(1));
		this.fixtures.post(TOOLS + "/appointments/" + foreignAppointment + "/cancel", this.service,
				"{\"phone\":\"" + PHONE + "\"}")
			.andExpect(status().isNotFound());
		this.fixtures.get("/api/v1/receptionist/audit", other.admin()).andExpect(jsonPath("$.totalItems").value(0));
		this.fixtures.get("/api/v1/receptionist/audit", this.clinic.receptionist()).andExpect(status().isForbidden());
	}

	@Test
	void callsAreRateLimitedPerHospital() throws Exception {
		for (int i = 0; i < 30; i++) {
			this.fixtures.get(TOOLS + "/hospital", this.service).andExpect(status().isOk());
		}
		this.fixtures.get(TOOLS + "/hospital", this.service).andExpect(status().isTooManyRequests());
		Clinic other = this.fixtures.clinic();
		this.fixtures
			.get(TOOLS + "/hospital", session(this.tokens.toolToken(other.hospital().getId(), this.sessionId)))
			.andExpect(status().isOk());
	}

	@Test
	void suspendedHospitalCannotUseTools() throws Exception {
		this.jdbc.update("update hospitals set status = 'SUSPENDED' where id = uuid_to_bin(?)",
				this.clinic.hospital().getId().toString());
		this.fixtures.get(TOOLS + "/hospital", this.service).andExpect(status().isBadRequest());
	}

	@Test
	void correlationIdIsKeptIfWellFormedAndReplacedOtherwise() throws Exception {
		this.mvc.perform(get("/actuator/info").header("X-Correlation-Id", "abc-12345678"))
			.andExpect(header().string("X-Correlation-Id", "abc-12345678"));
		String replaced = this.mvc.perform(get("/actuator/info").header("X-Correlation-Id", "bad value\u0001"))
			.andReturn()
			.getResponse()
			.getHeader("X-Correlation-Id");
		assertThat(replaced).hasSize(36);
	}

	private ResultActions book(String patientId, String startAt, String key) throws Exception {
		return this.mvc.perform(post(TOOLS + "/appointments").header(HttpHeaders.AUTHORIZATION, this.service.bearer())
			.header("Idempotency-Key", key)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"patientId\":\"%s\",\"doctorId\":\"%s\",\"startAt\":\"%s\"}".formatted(patientId,
					this.clinic.doctorId(), startAt)));
	}

	private Session mint(String scope, String hospitalId, Instant issuedAt) {
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
			.issuer("niva-backend")
			.audience(List.of(ServiceTokens.AUDIENCE_TOOLS))
			.subject("ai-receptionist")
			.issuedAt(issuedAt)
			.expiresAt(issuedAt.plusSeconds(180))
			.claim(ServiceTokens.SCOPE_CLAIM, scope)
			.claim(ServiceTokens.SESSION_ID, this.sessionId.toString());
		if (hospitalId != null) {
			claims.claim(JwtClaims.HOSPITAL_ID, hospitalId);
		}
		return session(this.encoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims.build()))
			.getTokenValue());
	}

	private static Session session(String token) {
		return new Session(token, null);
	}

}
