package com.niva.backend.patient;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class PatientIntegrationTests {

	private static final String PATIENTS = "/api/v1/patients";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private PatientDirectory directory;

	private Hospital hospital;

	private Session receptionist;

	private final String phone = "98" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L);

	@BeforeEach
	void setUp() throws Exception {
		this.hospital = this.fixtures.hospital();
		this.receptionist = this.fixtures.sessionOf(Role.RECEPTIONIST, this.hospital.getId());
	}

	@Test
	void registersFindsAndUpdatesWithoutLoggingPersonalData(CapturedOutput output) throws Exception {
		ResultActions created = create(this.receptionist, "Asha Verma", this.phone).andExpect(status().isCreated())
			.andExpect(jsonPath("$.phone").value("+91" + this.phone))
			.andExpect(jsonPath("$.dateOfBirth").value("1990-02-28"));
		String id = TestFixtures.read(created, "$.id");

		search(this.receptionist, "verma").andExpect(jsonPath("$.items[0].id").value(id));
		search(this.receptionist, "0" + this.phone.substring(0, 6)).andExpect(jsonPath("$.items[0].id").value(id));
		search(this.receptionist, "%").andExpect(jsonPath("$.totalItems").value(0)); // no wildcard injection
		search(this.receptionist, "").andExpect(jsonPath("$.totalItems").value(1));

		this.fixtures.call(HttpMethod.PUT, PATIENTS + "/" + id, this.receptionist, body("Asha V. Rao", this.phone))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fullName").value("Asha V. Rao"));
		create(this.receptionist, "Duplicate", "+91 " + this.phone).andExpect(status().isConflict());

		assertThat(output.getAll()).doesNotContain(this.phone, "Asha", "1990-02-28");
	}

	@Test
	void phoneIsUniquePerHospitalOnlyAndRecordsStayInTheirHospital() throws Exception {
		String id = TestFixtures.read(create(this.receptionist, "Asha Verma", this.phone), "$.id");
		Session other = this.fixtures.sessionOf(Role.RECEPTIONIST, this.fixtures.hospital().getId());

		this.fixtures.get(PATIENTS + "/" + id, other).andExpect(status().isNotFound());
		this.fixtures.call(HttpMethod.PUT, PATIENTS + "/" + id, other, body("X", this.phone))
			.andExpect(status().isNotFound());
		search(other, this.phone).andExpect(jsonPath("$.totalItems").value(0));
		create(other, "Same Phone", this.phone).andExpect(status().isCreated());
	}

	@Test
	void staffSeeMaskedNumbersAndBirthDatesUntilTheyRevealThemWithAReason() throws Exception {
		String id = TestFixtures.read(create(this.receptionist, "Asha Verma", this.phone), "$.id");
		String masked = "+••••••••" + this.phone.substring(6);
		search(this.receptionist, this.phone).andExpect(jsonPath("$.items[0].phone").value(masked)) // still found by number
			.andExpect(jsonPath("$.items[0].contactPhone").value(masked))
			.andExpect(jsonPath("$.items[0].dateOfBirth").isEmpty())
			.andExpect(jsonPath("$.items[0].birthYear").value(1990))
			.andExpect(jsonPath("$.items[0].masked").value(true));
		this.fixtures.get(PATIENTS + "/" + id, this.receptionist).andExpect(jsonPath("$.phone").value(masked));

		String reveal = PATIENTS + "/" + id + "/reveal";
		this.fixtures.post(reveal, this.receptionist, "{}").andExpect(status().isBadRequest());
		this.fixtures.post(reveal, this.receptionist, "{\"reason\":\"CURIOSITY\"}").andExpect(status().isBadRequest());
		this.fixtures.post(reveal, this.receptionist, "{\"reason\":\"BOOKING\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.phone").value("+91" + this.phone))
			.andExpect(jsonPath("$.contactPhone").value("+91" + this.phone))
			.andExpect(jsonPath("$.dateOfBirth").value("1990-02-28"));
		this.fixtures.post(reveal, this.receptionist, "{\"reason\":\"BOOKING\"}").andExpect(status().isOk());
		Session admin = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.hospital.getId());
		this.fixtures.get("/api/v1/access-log?patientId=" + id + "&action=REVEALED", admin)
			.andExpect(jsonPath("$.totalItems").value(2)) // every reveal, unlike views
			.andExpect(jsonPath("$.items[0].reason").value("BOOKING"));
		this.fixtures.get("/api/v1/access-log?patientId=" + id + "&reason=CALLING_PATIENT", admin)
			.andExpect(jsonPath("$.totalItems").value(0));

		Session elsewhere = this.fixtures.sessionOf(Role.RECEPTIONIST, this.fixtures.hospital().getId());
		this.fixtures.post(reveal, elsewhere, "{\"reason\":\"BOOKING\"}").andExpect(status().isNotFound());
		this.fixtures.post(reveal, this.fixtures.sessionOf(Role.DOCTOR, this.hospital.getId()), "{\"reason\":\"OTHER\"}")
			.andExpect(status().isForbidden());
	}

	@Test
	void doctorsAndPlatformAdminsHaveNoAccess() throws Exception {
		for (Session session : new Session[] { this.fixtures.sessionOf(Role.DOCTOR, this.hospital.getId()),
				this.fixtures.login(this.fixtures.platformAdmin()) }) {
			search(session, "a").andExpect(status().isForbidden());
			create(session, "A", this.phone).andExpect(status().isForbidden());
			this.fixtures.get(PATIENTS + "/" + UUID.randomUUID(), session).andExpect(status().isForbidden());
		}
		create(this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.hospital.getId()), "A", this.phone)
			.andExpect(status().isCreated());
	}

	@Test
	void invalidInputIsRejected() throws Exception {
		create(this.receptionist, " ", this.phone).andExpect(status().isBadRequest());
		create(this.receptionist, "A", "123").andExpect(status().isBadRequest());
		this.fixtures.post(PATIENTS, this.receptionist,
				"{\"fullName\":\"A\",\"phone\":\"%s\",\"dateOfBirth\":\"2999-01-01\"}".formatted(this.phone))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.dateOfBirth").exists());
	}

	@Test
	void findOrCreateReusesTheRecordWithTheSamePhone() {
		TenantContext.runAs(TenantScope.hospital(this.hospital.getId()), () -> {
			var first = this.directory.findOrCreate("Asha Verma", this.phone, null);
			var second = this.directory.findOrCreate("Someone Else", "+91" + this.phone, null);
			assertThat(first.created()).isTrue();
			assertThat(second.created()).isFalse();
			assertThat(second.patient()).isEqualTo(first.patient());
		});
	}

	private ResultActions create(Session session, String name, String phone) throws Exception {
		return this.fixtures.post(PATIENTS, session, body(name, phone));
	}

	private ResultActions search(Session session, String query) throws Exception {
		return this.fixtures.post(PATIENTS + "/search", session, "{\"query\":\"" + query + "\"}");
	}

	private static String body(String name, String phone) {
		return """
				{"fullName":"%s","phone":"%s","dateOfBirth":"1990-02-28","gender":"FEMALE","notes":"Prefers mornings"}"""
			.formatted(name, phone);
	}

}
