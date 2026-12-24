package com.niva.backend.devtools;

import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class DevToolsIntegrationTests {

	private static final String SERVICES = "/api/v1/dev-tools/services";

	@Autowired
	private TestFixtures fixtures;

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
		assertThat(body).doesNotContainIgnoringCase("secret\":").doesNotContain("password");
		this.fixtures.get(SERVICES, clinic.receptionist()).andExpect(status().isForbidden());
		this.fixtures.get(SERVICES, clinic.doctor()).andExpect(status().isForbidden());
		this.fixtures.get(SERVICES, this.fixtures.login(this.fixtures.platformAdmin())).andExpect(status().isForbidden());
	}

}
