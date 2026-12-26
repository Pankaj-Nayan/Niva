package com.niva.backend.hospital;

import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class CurrentHospitalIntegrationTests {

	private static final String PATH = "/api/v1/hospital";

	@Autowired
	private TestFixtures fixtures;

	@Test
	void staffSeeOnlyTheirOwnHospital() throws Exception {
		Clinic first = this.fixtures.clinic();
		Clinic second = this.fixtures.clinic();
		this.fixtures.get(PATH, first.doctor())
			.andExpect(jsonPath("$.id").value(first.hospital().getId().toString()))
			.andExpect(jsonPath("$.timeZone").value(first.hospital().zoneId().getId()))
			.andExpect(jsonPath("$.demo").value(false));
		this.fixtures.get(PATH, second.receptionist())
			.andExpect(jsonPath("$.id").value(second.hospital().getId().toString()));
		this.fixtures.get(PATH, this.fixtures.login(this.fixtures.platformAdmin())).andExpect(status().isForbidden());
		this.fixtures.get(PATH, null).andExpect(status().isUnauthorized());
	}

}
