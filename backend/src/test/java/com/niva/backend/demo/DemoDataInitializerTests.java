package com.niva.backend.demo;

import java.time.Clock;
import java.time.LocalDate;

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
		this.fixtures.get("/api/v1/information", reception).andExpect(jsonPath("$.length()").value(3));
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

	@Test
	void isNotPartOfANormalApplication() {
		assertThat(this.context.getBeanNamesForType(DemoDataInitializer.class)).isEmpty();
	}

	private void seed(String password) {
		new DemoDataInitializer(this.jdbc, this.passwordEncoder, this.transactionManager, this.encryption, this.clock,
				password)
			.run(null);
	}

	private TestFixtures.Session login(String name) throws Exception {
		String token = TestFixtures.read(this.fixtures.post("/api/v1/auth/login", null, """
				{"email":"%s@demo.test","password":"%s"}""".formatted(name, TestFixtures.PASSWORD)), "$.accessToken");
		return new TestFixtures.Session(token, null);
	}

}
