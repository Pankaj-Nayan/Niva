package com.niva.backend.demo;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.niva.backend.receptionist.DemoPatients;
import com.niva.backend.shared.crypto.Encryption;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class DemoDataInitializerTests {

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private Encryption encryption;

	@Autowired
	private Clock clock;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private ApplicationContext context;

	@Test
	void createsAWorkingHospitalOnce(CapturedOutput output) throws Exception {
		seed(TestFixtures.PASSWORD);
		seed(TestFixtures.PASSWORD);

		for (String name : new String[] { "platform", "admin", "reception", "doctor" }) {
			this.fixtures.post("/api/v1/auth/login", null, """
					{"email":"%s@demo.test","password":"%s"}""".formatted(name, TestFixtures.PASSWORD))
				.andExpect(status().isOk());
		}
		TestFixtures.Session reception = login("reception");
		this.fixtures.get("/api/v1/departments", reception).andExpect(jsonPath("$.length()").value(4));
		this.fixtures.get("/api/v1/information", reception)
			.andExpect(jsonPath("$.length()").value(DemoDataInitializer.INFORMATION.size()))
			.andExpect(jsonPath("$[?(@.title == 'Visiting rules')]").isNotEmpty());
		this.fixtures.get("/api/v1/doctors", reception).andExpect(jsonPath("$.length()").value(4));
		this.fixtures.post("/api/v1/patients/search", reception, "{\"query\":\"asha\"}")
			.andExpect(jsonPath("$.items[0].phone").value("+••••••••0001")); // masked
		assertThat(this.jdbc.sql("""
				SELECT COUNT(*) FROM appointments a JOIN hospitals h ON h.id = a.hospital_id WHERE h.code = 'demo'""")
			.query(Long.class)
			.single()).isGreaterThanOrEqualTo(15); // the general physician works every day
		LocalDate today = LocalDate.now(this.clock);
		this.fixtures.get("/api/v1/appointments?from=" + today + "&to=" + today.plusDays(1), reception)
			.andExpect(jsonPath("$[?(@.reason == 'Blood test results')]").isNotEmpty());
		assertThat(output).doesNotContain(TestFixtures.PASSWORD);
	}

	/** As if the demo database was made before the assistant settings and the nurse existed. */
	@Test
	void addsOnlyWhatAnOlderDemoHospitalLacks(CapturedOutput output) throws Exception {
		seed(TestFixtures.PASSWORD);
		this.jdbc.sql("""
				DELETE s FROM receptionist_settings s JOIN hospitals h ON h.id = s.hospital_id WHERE h.code = 'demo'""")
			.update();
		this.jdbc.sql("DELETE FROM identity_users WHERE email = 'nurse@demo.test'").update();
		this.jdbc.sql("""
				UPDATE departments d JOIN hospitals h ON h.id = d.hospital_id SET d.name = 'Renamed by an admin'
				WHERE h.code = 'demo' AND d.name = 'Cardiology'""").update();
		this.jdbc.sql("DELETE k FROM knowledge_documents k JOIN hospitals h ON h.id = k.hospital_id "
				+ "WHERE h.code = 'demo' AND k.topic = 'VISITING'").update();
		this.fixtures.get("/api/v1/public/hospitals/demo", null).andExpect(status().isNotFound()); // "no online chat"
		Map<String, Long> before = counts();

		seed("another-password-than-before");

		this.fixtures.get("/api/v1/public/hospitals/demo", null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Niva Demo Hospital"));
		Map<String, Long> after = counts();
		assertThat(after.get("receptionist_settings")).isEqualTo(1);
		assertThat(after.get("identity_users")).isEqualTo(before.get("identity_users") + 1);
		before.keySet()
			.stream()
			.filter(table -> !table.equals("receptionist_settings") && !table.equals("identity_users"))
			.forEach(table -> assertThat(after.get(table)).as(table).isEqualTo(before.get(table)));
		assertThat(this.jdbc.sql("""
				SELECT COUNT(*) FROM departments d JOIN hospitals h ON h.id = d.hospital_id
				WHERE h.code = 'demo' AND d.name = 'Renamed by an admin'""").query(Long.class).single())
			.as("what exists is not changed")
			.isEqualTo(1);
		this.fixtures.post("/api/v1/auth/login", null, """
				{"email":"reception@demo.test","password":"%s"}""".formatted(TestFixtures.PASSWORD))
			.andExpect(status().isOk()); // existing passwords are kept
		this.fixtures.post("/api/v1/auth/login", null, """
				{"email":"nurse@demo.test","password":"another-password-than-before"}""").andExpect(status().isOk());
		assertThat(output).contains("added what it lacked: assistant settings, nurse@demo.test")
			.doesNotContain("another-password-than-before");

		seed(TestFixtures.PASSWORD);
		assertThat(counts()).isEqualTo(after);
		this.jdbc.sql("""
				UPDATE departments d JOIN hospitals h ON h.id = d.hospital_id SET d.name = 'Cardiology'
				WHERE h.code = 'demo' AND d.name = 'Renamed by an admin'""").update();
		information("Visiting rules", "VISITING", "Visiting hours are from 16:00 to 18:00 every day.");
	}

	/** As if the demo database was made before hospital information existed. */
	@Test
	void addsHospitalInformationOnlyWhereThereIsNone(CapturedOutput output) throws Exception {
		seed(TestFixtures.PASSWORD);
		this.jdbc.sql("DELETE k FROM knowledge_documents k JOIN hospitals h ON h.id = k.hospital_id "
				+ "WHERE h.code = 'demo'").update();
		Map<String, Long> before = counts();

		seed(TestFixtures.PASSWORD);

		Map<String, Long> after = counts();
		assertThat(after.get("knowledge_documents")).isEqualTo(DemoDataInitializer.INFORMATION.size());
		before.keySet()
			.stream()
			.filter(table -> !table.equals("knowledge_documents"))
			.forEach(table -> assertThat(after.get(table)).as(table).isEqualTo(before.get(table)));
		assertThat(output).contains("added what it lacked: hospital information");
		assertThat(this.jdbc.sql("""
				SELECT COUNT(*) FROM knowledge_documents k JOIN hospitals h ON h.id = k.hospital_id
				JOIN identity_users u ON u.id = k.updated_by
				WHERE h.code = 'demo' AND u.email = 'admin@demo.test'""").query(Long.class).single())
			.as("signed by the demo admin")
			.isEqualTo(DemoDataInitializer.INFORMATION.size());
		assertThat(this.jdbc.sql("""
				SELECT k.content FROM knowledge_documents k JOIN hospitals h ON h.id = k.hospital_id
				WHERE h.code = 'demo' AND k.title = 'Visiting rules'""").query(String.class).single())
			.contains("Visiting hours are from 16:00 to 18:00");
		this.fixtures.get("/api/v1/information", login("reception"))
			.andExpect(jsonPath("$[*].title").value(hasItem("Parking")));

		seed(TestFixtures.PASSWORD);
		assertThat(counts()).isEqualTo(after);
	}

	/** As if the demo database was made before visitors could sign in as a patient, or weeks ago. */
	@Test
	void keepsSomethingToSeeForThePatientsToSignInAs(CapturedOutput output) {
		seed(TestFixtures.PASSWORD);
		Map<String, Long> before = counts();
		assertThat(ahead()).isEqualTo(2);
		String theirs = """
				(SELECT p.id FROM patients p LEFT JOIN patients g ON g.id = p.guardian_id
				WHERE COALESCE(p.phone, g.phone) IN ('+919000000011', '+919000000012', '+919000000013'))""";
		this.jdbc.sql("UPDATE appointments SET status = 'CANCELLED' WHERE patient_id IN " + theirs).update();
		this.jdbc.sql("UPDATE medicine_reminders SET start_date = '2026-01-01', end_date = '2026-01-31' WHERE patient_id IN "
				+ theirs)
			.update();

		seed(TestFixtures.PASSWORD);

		assertThat(ahead()).isEqualTo(2);
		assertThat(output).contains("added what it lacked: patients to sign in as");
		Map<String, Long> after = counts();
		assertThat(after.get("patients")).isEqualTo(before.get("patients"));
		assertThat(after.get("medicine_reminders")).isEqualTo(before.get("medicine_reminders") + 1);
		seed(TestFixtures.PASSWORD);
		assertThat(counts()).isEqualTo(after);
	}

	private Long ahead() {
		return this.jdbc.sql("""
				SELECT COUNT(*) FROM appointments a JOIN patients p ON p.id = a.patient_id
				LEFT JOIN patients g ON g.id = p.guardian_id
				WHERE a.status = 'BOOKED' AND a.start_at > UTC_TIMESTAMP()
				AND COALESCE(p.phone, g.phone) IN ('+919000000011', '+919000000013')""").query(Long.class).single();
	}

	/** Nor can anybody sign in as a demo patient there, although the demo hospital and its patients exist. */
	@Test
	void isNotPartOfANormalApplication() throws Exception {
		assertThat(this.context.getBeanNamesForType(DemoDataInitializer.class)).isEmpty();
		assertThat(this.context.getBeanNamesForType(DemoPatients.class)).isEmpty();
		seed(TestFixtures.PASSWORD);
		this.fixtures.get("/api/v1/public/hospitals/demo", null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.demoPatients").isEmpty());
		Long devices = devices();
		this.fixtures.post("/api/v1/public/hospitals/demo/session/demo", null, """
				{"patient":"nikhil","language":"ENGLISH"}""")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.token").doesNotExist());
		assertThat(devices()).as("nobody was signed in").isEqualTo(devices);
	}

	private Long devices() {
		return this.jdbc.sql("SELECT COUNT(*) FROM patient_devices d JOIN hospitals h ON h.id = d.hospital_id "
				+ "WHERE h.code = 'demo'").query(Long.class).single();
	}

	private void seed(String password) {
		new DemoDataInitializer(this.jdbc, this.passwordEncoder, this.transactionManager, this.encryption, this.clock,
				password)
			.run(null);
	}

	/** Rows of the demo hospital, per table. */
	private Map<String, Long> counts() {
		Map<String, Long> counts = new TreeMap<>();
		for (String table : List.of("receptionist_settings", "departments", "doctors", "knowledge_documents",
				"patients", "appointments", "medicine_reminders")) {
			counts.put(table, this.jdbc.sql("SELECT COUNT(*) FROM " + table
					+ " t JOIN hospitals h ON h.id = t.hospital_id WHERE h.code = 'demo'").query(Long.class).single());
		}
		counts.put("identity_users", this.jdbc.sql("SELECT COUNT(*) FROM identity_users WHERE email LIKE '%@demo.test'")
			.query(Long.class)
			.single());
		return counts;
	}

	/** Puts back a text the test deleted, for the other test of the shared demo hospital. */
	private void information(String title, String topic, String content) {
		this.jdbc.sql("""
				INSERT INTO knowledge_documents (id, hospital_id, title, topic, content, updated_by, created_at,
				    updated_at, version)
				SELECT UUID_TO_BIN(UUID()), h.id, ?, ?, ?, u.id, NOW(6), NOW(6), 0
				FROM hospitals h JOIN identity_users u ON u.email = 'admin@demo.test' WHERE h.code = 'demo'""")
			.params(title, topic, content)
			.update();
	}

	private TestFixtures.Session login(String name) throws Exception {
		String token = TestFixtures.read(this.fixtures.post("/api/v1/auth/login", null, """
				{"email":"%s@demo.test","password":"%s"}""".formatted(name, TestFixtures.PASSWORD)), "$.accessToken");
		return new TestFixtures.Session(token, null);
	}

}
