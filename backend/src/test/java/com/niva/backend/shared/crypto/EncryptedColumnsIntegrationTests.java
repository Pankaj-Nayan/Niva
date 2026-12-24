package com.niva.backend.shared.crypto;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class EncryptedColumnsIntegrationTests {

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EncryptPatientData migration;

	@Autowired
	private Encryption encryption;

	private Clinic clinic;

	private String patient;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.patient = "/api/v1/patients/" + this.clinic.patientId();
	}

	@Test
	void theDatabaseHoldsNoReadablePatientDetails() throws Exception {
		saveDetails();
		String appointment = book("Chest pain since Monday");
		this.fixtures.post("/api/v1/appointments/" + appointment + "/cancel", this.clinic.receptionist(),
				"{\"reason\":\"Went to a cardiologist\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reason").value("Chest pain since Monday"))
			.andExpect(jsonPath("$.cancelReason").value("Went to a cardiologist"));

		this.fixtures.post(this.patient + "/reveal", this.clinic.receptionist(), "{\"reason\":\"CONFIRMING_IDENTITY\"}")
			.andExpect(jsonPath("$.dateOfBirth").value("1990-02-28"));
		this.fixtures.get(this.patient, this.clinic.receptionist())
			.andExpect(jsonPath("$.email").value("asha@example.test"))
			.andExpect(jsonPath("$.dateOfBirth").isEmpty())
			.andExpect(jsonPath("$.birthYear").value(1990))
			.andExpect(jsonPath("$.gender").value("FEMALE"))
			.andExpect(jsonPath("$.notes").value("ವ್ಹೀಲ್‌ಚೇರ್ needed"));

		assertThat(patientRow().values()).allSatisfy(EncryptedColumnsIntegrationTests::isEncrypted);
		assertThat(appointmentRow(appointment).values()).allSatisfy(EncryptedColumnsIntegrationTests::isEncrypted);
		List<Map<String, Object>> messages = this.jdbc.queryForList(
				"select recipient, variables from notifications where reference_id = uuid_to_bin(?)", appointment);
		assertThat(messages).isNotEmpty();
		assertThat(messages.toString()).doesNotContain("asha@", "Asha");
	}

	@Test
	void theLongestAllowedTextsFit() throws Exception {
		String notes = "😷".repeat(250); // 500 characters in Java, 4 bytes each pair
		this.fixtures.call(HttpMethod.PUT, this.patient, this.clinic.admin(),
				"{\"fullName\":\"Asha\",\"phone\":\"9876543210\",\"notes\":\"" + notes + "\"}")
			.andExpect(status().isOk());
		this.fixtures.get(this.patient, this.clinic.admin()).andExpect(jsonPath("$.notes").value(notes));
		String reason = "ಜ".repeat(200);
		this.fixtures.get("/api/v1/appointments/" + book(reason), this.clinic.admin())
			.andExpect(jsonPath("$.reason").value(reason));
	}

	@Test
	void theMigrationEncryptsOldRowsOnceAndLeavesTheOthers() throws Exception {
		saveDetails();
		Map<String, Object> before = patientRow();
		String appointment = book("Fever");
		this.jdbc.update("update appointments set reason = 'v1.0 of the plan', cancel_reason = 'old text' "
				+ "where id = uuid_to_bin(?)", appointment);

		this.migration.encryptAll(this.jdbc);

		assertThat(patientRow()).isEqualTo(before);
		Map<String, Object> migrated = appointmentRow(appointment);
		assertThat(migrated.values()).allSatisfy(EncryptedColumnsIntegrationTests::isEncrypted);
		this.fixtures.get("/api/v1/appointments/" + appointment, this.clinic.receptionist())
			.andExpect(jsonPath("$.reason").value("v1.0 of the plan"))
			.andExpect(jsonPath("$.cancelReason").value("old text"));

		this.migration.encryptAll(this.jdbc);
		assertThat(appointmentRow(appointment)).isEqualTo(migrated);
	}

	@Test
	void theMigrationStopsAtValuesOfAnUnknownKey() {
		String foreign = "v1.00000000." + "A".repeat(50);
		assertThatThrownBy(() -> this.encryption.isEncrypted(foreign, "patients.notes"))
			.hasMessageContaining("not configured");
	}

	@Test
	void aValueOfAnotherColumnIsRejected() {
		String email = this.encryption.encrypt("a", "patients.email");
		assertThatThrownBy(() -> this.encryption.decrypt(email, "patients.notes"))
			.isInstanceOf(IllegalStateException.class);
	}

	private void saveDetails() throws Exception {
		this.fixtures.call(HttpMethod.PUT, this.patient, this.clinic.admin(), """
				{"fullName":"Asha Verma","phone":"9876543210","email":"asha@example.test","dateOfBirth":"1990-02-28",
				"gender":"FEMALE","notes":"ವ್ಹೀಲ್‌ಚೇರ್ needed"}""").andExpect(status().isOk());
	}

	private String book(String reason) throws Exception {
		return TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(), """
				{"patientId":"%s","doctorId":"%s","startAt":"%s","reason":"%s"}""".formatted(this.clinic.patientId(),
				this.clinic.doctorId(), this.clinic.slot(1, "10:00"), reason)).andExpect(status().isCreated()), "$.id");
	}

	private Map<String, Object> patientRow() {
		return row("select email, date_of_birth, gender, notes from patients where id = uuid_to_bin(?)",
				this.clinic.patientId());
	}

	private Map<String, Object> appointmentRow(String id) {
		return row("select reason, cancel_reason from appointments where id = uuid_to_bin(?)", UUID.fromString(id));
	}

	private Map<String, Object> row(String sql, UUID id) {
		return this.jdbc.queryForMap(sql, id.toString());
	}

	private static void isEncrypted(Object value) {
		assertThat(value).asString().matches("v1\\.[0-9a-f]{8}\\.[A-Za-z0-9_-]{38,}");
	}

}
