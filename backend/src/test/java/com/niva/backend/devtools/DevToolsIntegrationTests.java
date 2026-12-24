package com.niva.backend.devtools;

import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class DevToolsIntegrationTests {

	private static final String SERVICES = "/api/v1/dev-tools/services";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private Environment environment;

	@Test
	void onlyHospitalAdminsSeeHowServicesAreSetUpAndNeverAKey() throws Exception {
		Clinic clinic = this.fixtures.clinic();
		String body = this.fixtures.get(SERVICES, clinic.admin())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.services[?(@.name == 'AI receptionist')].mode").isNotEmpty())
			.andExpect(jsonPath("$.services[?(@.name == 'SMS')].purpose").isNotEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		for (String secret : new String[] { "niva.receptionist.voice.api-secret", "niva.receptionist.voice.api-key",
				"niva.notification.twilio.api-key-secret", "niva.messaging.twilio-auth-token", "spring.mail.password" }) {
			String value = this.environment.getProperty(secret);
			if (value != null && value.length() >= 4) {
				assertThat(body).as(secret).doesNotContain(value);
			}
		}
		this.fixtures.get(SERVICES, clinic.receptionist()).andExpect(status().isForbidden());
		this.fixtures.get(SERVICES, clinic.doctor()).andExpect(status().isForbidden());
		this.fixtures.get(SERVICES, this.fixtures.login(this.fixtures.platformAdmin())).andExpect(status().isForbidden());
	}

}
