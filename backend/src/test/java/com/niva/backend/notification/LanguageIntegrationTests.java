package com.niva.backend.notification;

import java.util.UUID;

import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingNotificationSender;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class LanguageIntegrationTests {

	private static final String LANGUAGE = "/api/v1/hospital/language";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private RecordingNotificationSender sender;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private ServiceTokenIssuer serviceTokens;

	private Clinic clinic;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
	}

	@Test
	void messagesUseThePatientsLanguageOrElseTheHospitals() throws Exception {
		assertThat(bookingMessage(this.clinic, 3)).startsWith("Appointment confirmed: ");

		setLanguage(this.clinic.admin(), "KANNADA").andExpect(status().isOk())
			.andExpect(jsonPath("$.language").value("KANNADA"));
		assertThat(bookingMessage(this.clinic, 4)).startsWith("ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಖಚಿತವಾಗಿದೆ: ");

		this.fixtures
			.call(HttpMethod.PUT, "/api/v1/patients/" + this.clinic.patientId(), this.clinic.receptionist(), """
					{"fullName":"Asha Verma","phone":"9876543210","email":"%s","language":"HINDI"}"""
				.formatted(this.clinic.patientEmail()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.language").value("HINDI"));
		String hindi = bookingMessage(this.clinic, 5);
		assertThat(hindi).startsWith("अपॉइंटमेंट पक्का हुआ: ");
		assertThat(hindi.codePoints().filter(Character::isLetter).filter(c -> c < 128).count()).isLessThan(5);
	}

	@Test
	void onlyAdminsChangeTheLanguageAndOnlyOfTheirOwnHospital() throws Exception {
		Clinic other = this.fixtures.clinic();
		setLanguage(this.clinic.receptionist(), "HINDI").andExpect(status().isForbidden());
		setLanguage(this.clinic.doctor(), "HINDI").andExpect(status().isForbidden());
		setLanguage(this.clinic.admin(), "FRENCH").andExpect(status().isBadRequest());
		setLanguage(this.clinic.admin(), "HINDI").andExpect(status().isOk());
		this.fixtures.get("/api/v1/hospital", other.admin()).andExpect(jsonPath("$.language").value("ENGLISH"));
		assertThat(bookingMessage(other, 3)).startsWith("Appointment confirmed: ");
	}

	@Test
	void staffInvitesUseTheHospitalsLanguage() throws Exception {
		setLanguage(this.clinic.admin(), "HINDI");
		String email = TestFixtures.uniqueEmail();
		this.fixtures
			.post("/api/v1/invites", this.clinic.admin(), "{\"email\":\"%s\",\"role\":\"DOCTOR\"}".formatted(email))
			.andExpect(status().isCreated());
		this.dispatcher.dispatchDue();
		assertThat(this.sender.sentTo(email).getFirst().body()).contains("डॉक्टर", "/accept-invite#token=");
	}

	@Test
	void theReceptionistStartsInTheHospitalsLanguageAndNewPatientsKeepTheConversations() throws Exception {
		setLanguage(this.clinic.admin(), "KANNADA");
		this.fixtures.get("/api/v1/receptionist/settings", this.clinic.receptionist())
			.andExpect(jsonPath("$.language").value("KANNADA"));
		String session = TestFixtures.read(this.fixtures
			.post("/api/v1/receptionist/sessions", this.clinic.receptionist(), "{\"language\":\"HINDI\",\"callerAgreed\":true}"),
				"$.id");
		Session service = new Session(
				this.serviceTokens.toolToken(this.clinic.hospital().getId(), UUID.fromString(session)), null);

		String patient = TestFixtures.read(this.fixtures.post("/api/v1/ai-tools/patients/find-or-create", service,
				"{\"fullName\":\"Ravi Kumar\",\"phone\":\"9811111111\"}"), "$.id");

		this.fixtures.get("/api/v1/patients/" + patient, this.clinic.receptionist())
			.andExpect(jsonPath("$.language").value("HINDI"));
	}

	private ResultActions setLanguage(Session session, String language) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, LANGUAGE, session, "{\"language\":\"" + language + "\"}");
	}

	private String bookingMessage(Clinic where, int daysAhead) throws Exception {
		this.fixtures.post("/api/v1/appointments", where.receptionist(), """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}"""
			.formatted(where.patientId(), where.doctorId(), where.slot(daysAhead, "10:00")))
			.andExpect(status().isCreated());
		this.dispatcher.dispatchDue();
		return this.sender.sentTo(where.patientEmail()).getLast().subject();
	}

}
