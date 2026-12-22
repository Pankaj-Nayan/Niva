package com.niva.backend.patient;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.crypto.Encryption;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class PatientPrivacyIntegrationTests {

	private static final String PHONE = "+919876543210";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Encryption encryption;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	private Clinic clinic;

	private String path;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.path = "/api/v1/patients/" + this.clinic.patientId();
		this.fixtures.call(HttpMethod.PUT, this.path, this.clinic.admin(), """
				{"fullName":"Asha Verma","phone":"%s","email":"asha@example.test","notes":"Wheelchair"}"""
			.formatted(PHONE)).andExpect(status().isOk());
	}

	@Test
	void anExportHoldsEverythingAboutThePatientAndNobodyElse() throws Exception {
		book("Back pain", "10:00");
		conversation(PHONE, "My back hurts");
		conversation("+919876500000", "Somebody else");

		String body = this.fixtures.get(this.path + "/export", this.clinic.admin())
			.andExpect(status().isOk())
			.andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.patient.notes").value("Wheelchair"))
			.andExpect(jsonPath("$.records.appointments[0].reason").value("Back pain"))
			.andExpect(jsonPath("$.records.messages[0].recipient").value("asha@example.test"))
			.andExpect(jsonPath("$.records.conversations.length()").value(1))
			.andExpect(jsonPath("$.records.conversations[0].messages[0].text").value("My back hurts"))
			.andExpect(jsonPath("$.records.conversations[0].questionsForStaff[0]").value("Is there parking?"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).doesNotContain("Somebody else");
		this.fixtures.get("/api/v1/access-log?action=EXPORTED", this.clinic.admin())
			.andExpect(jsonPath("$.totalItems").value(1));
	}

	@Test
	void anonymizingRemovesEverythingThatIdentifiesThePatient() throws Exception {
		String appointment = book("Back pain", "10:00");
		UUID session = conversation(PHONE, "My back hurts");
		UUID other = conversation("+919876500000", "Somebody else");
		this.fixtures.post(this.path + "/anonymize", this.clinic.admin(), null).andExpect(status().isConflict());
		this.fixtures.get(this.path, this.clinic.admin()).andExpect(jsonPath("$.fullName").value("Asha Verma"));
		assertThat(count("receptionist_messages", "session_id", session)).isEqualTo(1);

		moveToThePast(appointment);
		this.fixtures.post(this.path + "/anonymize", this.clinic.admin(), null).andExpect(status().isNoContent());

		this.fixtures.get(this.path, this.clinic.admin()).andExpect(status().isNotFound());
		this.fixtures.get(this.path + "/export", this.clinic.admin()).andExpect(status().isNotFound());
		this.fixtures.post("/api/v1/patients/search", this.clinic.admin(), "{}")
			.andExpect(jsonPath("$.totalItems").value(0));
		this.fixtures.get("/api/v1/appointments/" + appointment, this.clinic.receptionist())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.patientName").value("Deleted patient"))
			.andExpect(jsonPath("$.patientPhone").isEmpty())
			.andExpect(jsonPath("$.reason").isEmpty());
		assertThat(count("notifications", "reference_id", UUID.fromString(appointment))).isZero();
		assertThat(count("receptionist_messages", "session_id", session)).isZero();
		assertThat(count("receptionist_callbacks", "session_id", session)).isZero();
		assertThat(count("receptionist_messages", "session_id", other)).isEqualTo(1);
		assertThat(this.jdbc.queryForMap(
				"select verified_phone, status, handoff_reason from receptionist_sessions where id = uuid_to_bin(?)",
				session.toString()))
			.containsEntry("verified_phone", null)
			.containsEntry("handoff_reason", null)
			.containsEntry("status", "ENDED");
		this.fixtures.get("/api/v1/access-log?patientId=" + this.clinic.patientId(), this.clinic.admin())
			.andExpect(jsonPath("$.items[0].recordType").value("APPOINTMENT"))
			.andExpect(jsonPath("$.items[1].action").value("ANONYMIZED"))
			.andExpect(jsonPath("$.items[1].patientName").isEmpty());
	}

	@Test
	void anAnonymizedPatientCantBeBookedAndThePhoneNumberIsFreeAgain() throws Exception {
		UUID hospital = this.clinic.hospital().getId();
		UUID session = conversation(PHONE, "Hello");
		Session patient = new Session(this.tokens.patientToken(hospital, session), null);
		this.fixtures.post(this.path + "/anonymize", this.clinic.admin(), null).andExpect(status().isNoContent());

		this.fixtures.get("/api/v1/my-care/appointments", patient).andExpect(status().isConflict());
		this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(), booking("Again", "11:00"))
			.andExpect(status().isNotFound());
		this.fixtures.call(HttpMethod.PUT, this.path, this.clinic.admin(),
				"{\"fullName\":\"Asha\",\"phone\":\"" + PHONE + "\"}")
			.andExpect(status().isNotFound());
		this.fixtures.post("/api/v1/patients", this.clinic.admin(),
				"{\"fullName\":\"Asha Verma\",\"phone\":\"" + PHONE + "\"}")
			.andExpect(status().isCreated());
	}

	@Test
	void onlyAdminsOfTheHospitalCanDoIt() throws Exception {
		Session stranger = this.fixtures.clinic().admin();
		for (Session session : new Session[] { this.clinic.receptionist(), this.clinic.doctor() }) {
			this.fixtures.get(this.path + "/export", session).andExpect(status().isForbidden());
			this.fixtures.post(this.path + "/anonymize", session, null).andExpect(status().isForbidden());
		}
		this.fixtures.get(this.path + "/export", stranger).andExpect(status().isNotFound());
		this.fixtures.post(this.path + "/anonymize", stranger, null).andExpect(status().isNotFound());
		this.fixtures.get(this.path, this.clinic.admin()).andExpect(jsonPath("$.fullName").value("Asha Verma"));
	}

	private String booking(String reason, String time) {
		return """
				{"patientId":"%s","doctorId":"%s","startAt":"%s","reason":"%s"}""".formatted(this.clinic.patientId(),
				this.clinic.doctorId(), this.clinic.slot(1, time), reason);
	}

	private String book(String reason, String time) throws Exception {
		return TestFixtures.read(this.fixtures
			.post("/api/v1/appointments", this.clinic.receptionist(), booking(reason, time))
			.andExpect(status().isCreated()), "$.id");
	}

	private void moveToThePast(String appointment) {
		LocalDateTime start = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);
		this.jdbc.update("update appointments set start_at = ?, end_at = ? where id = uuid_to_bin(?)", start,
				start.plusMinutes(20), appointment);
	}

	/** Handed over to staff, with one message and one question. */
	private UUID conversation(String phone, String text) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", this.clinic.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		String hospital = this.clinic.hospital().getId().toString();
		UUID session = TenantContext.callAs(TenantScope.hospital(this.clinic.hospital().getId()),
				() -> this.chat.startForPatient(phone, Language.ENGLISH).getId());
		this.jdbc.update("update receptionist_sessions set handoff_reason = ? where id = uuid_to_bin(?)",
				this.encryption.encrypt("Pain", "receptionist_sessions.handoff_reason"), session.toString());
		this.jdbc.update("""
				insert into receptionist_messages (id, hospital_id, session_id, position, author, content, created_at)
				values (uuid_to_bin(uuid()), uuid_to_bin(?), uuid_to_bin(?), 0, 'CALLER', ?, utc_timestamp(6))""",
				hospital, session.toString(), this.encryption.encrypt(text, "receptionist_messages.content"));
		this.jdbc.update("""
				insert into receptionist_callbacks (id, hospital_id, session_id, phone, language, question, status,
					created_at, version)
				values (uuid_to_bin(uuid()), uuid_to_bin(?), uuid_to_bin(?), ?, 'ENGLISH', ?, 'OPEN',
					utc_timestamp(6), 0)""", hospital, session.toString(), phone,
				this.encryption.encrypt("Is there parking?", "receptionist_callbacks.question"));
		return session;
	}

	private int count(String table, String column, UUID id) {
		return this.jdbc.queryForObject("select count(*) from " + table + " where " + column + " = uuid_to_bin(?)",
				Integer.class, id.toString());
	}

}
