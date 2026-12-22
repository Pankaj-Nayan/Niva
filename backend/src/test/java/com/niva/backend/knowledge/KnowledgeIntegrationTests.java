package com.niva.backend.knowledge;

import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class KnowledgeIntegrationTests {

	private static final String PATH = "/api/v1/information";

	@Autowired
	private TestFixtures fixtures;

	private Session admin;

	private Session receptionist;

	private Session doctor;

	@BeforeEach
	void setUp() throws Exception {
		var hospital = this.fixtures.hospital().getId();
		this.admin = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, hospital);
		this.receptionist = this.fixtures.sessionOf(Role.RECEPTIONIST, hospital);
		this.doctor = this.fixtures.sessionOf(Role.DOCTOR, hospital);
	}

	@Test
	void adminManagesDocumentsAndTheFrontDeskReadsThem() throws Exception {
		String id = TestFixtures.read(add(this.admin, "Visiting hours", "ಭೇಟಿ ಸಮಯ: 16:00 - 18:00")
			.andExpect(status().isCreated()), "$.id");
		add(this.admin, "visiting HOURS", "Other").andExpect(status().isConflict());
		this.fixtures.get(PATH, this.receptionist)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].title").value("Visiting hours"))
			.andExpect(jsonPath("$[0].content").doesNotExist());

		this.fixtures.call(HttpMethod.PUT, PATH + "/" + id, this.admin, body("Visiting hours", "17:00\\r\\n18:00"))
			.andExpect(status().isOk());
		this.fixtures.get(PATH + "/" + id, this.receptionist).andExpect(jsonPath("$.content").value("17:00\n18:00"));

		this.fixtures.call(HttpMethod.DELETE, PATH + "/" + id, this.admin, null).andExpect(status().isNoContent());
		this.fixtures.get(PATH + "/" + id, this.admin).andExpect(status().isNotFound());
	}

	@Test
	void onlyAdminsWrite() throws Exception {
		String id = TestFixtures.read(add(this.admin, "Fees", "Consultation: 500 rupees"), "$.id");
		for (Session session : new Session[] { this.receptionist, this.doctor }) {
			add(session, "Other", "x").andExpect(status().isForbidden());
			this.fixtures.call(HttpMethod.PUT, PATH + "/" + id, session, body("Fees", "free"))
				.andExpect(status().isForbidden());
			this.fixtures.call(HttpMethod.DELETE, PATH + "/" + id, session, null).andExpect(status().isForbidden());
		}
		this.fixtures.get(PATH, this.doctor).andExpect(status().isForbidden());
		this.fixtures.get(PATH, null).andExpect(status().isUnauthorized());
	}

	@Test
	void otherHospitalsDocumentsDontExist() throws Exception {
		String id = TestFixtures.read(add(this.admin, "Fees", "500"), "$.id");
		Session stranger = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.fixtures.hospital().getId());
		this.fixtures.get(PATH, stranger).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(PATH + "/" + id, stranger).andExpect(status().isNotFound());
		this.fixtures.call(HttpMethod.PUT, PATH + "/" + id, stranger, body("Fees", "0")).andExpect(status().isNotFound());
		this.fixtures.call(HttpMethod.DELETE, PATH + "/" + id, stranger, null).andExpect(status().isNotFound());
		add(stranger, "Fees", "900").andExpect(status().isCreated()); // titles are unique per hospital
		this.fixtures.get(PATH + "/" + id, this.admin).andExpect(jsonPath("$.content").value("500"));
	}

	@Test
	void invalidDocumentsAreRejected() throws Exception {
		add(this.admin, "", "x").andExpect(status().isBadRequest());
		add(this.admin, "Fees", " ").andExpect(status().isBadRequest());
		add(this.admin, "Fees", "x".repeat(8_001)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.content").exists());
		this.fixtures.post(PATH, this.admin, body("Fees", "x").replace("OTHER", "SECRET"))
			.andExpect(status().isBadRequest());
	}

	private ResultActions add(Session session, String title, String content) throws Exception {
		return this.fixtures.post(PATH, session, body(title, content));
	}

	private static String body(String title, String content) {
		return "{\"title\":\"%s\",\"topic\":\"OTHER\",\"content\":\"%s\"}".formatted(title, content);
	}

}
