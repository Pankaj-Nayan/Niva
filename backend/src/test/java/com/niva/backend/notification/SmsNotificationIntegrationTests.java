package com.niva.backend.notification;

import java.util.Map;

import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingSmsSender;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Patients without an e-mail address get text messages. */
@IntegrationTest
class SmsNotificationIntegrationTests {

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private RecordingSmsSender sms;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
	}

	@Test
	void aBookingIsConfirmedBySms() throws Exception {
		assertThat(outcomeOf("+919700000001")).containsEntry("status", "SENT").containsEntry("attempts", 1);
		assertThat(this.sms.sentTo("+919700000001")).contains(this.clinic.hospital().getName(), "Ravi Kumar");
	}

	@Test
	void aRefusedNumberIsNotTriedAgainButAnOutageIs() throws Exception {
		this.sms.refuse("+919700000002");
		assertThat(outcomeOf("+919700000002")).containsEntry("status", "FAILED")
			.containsEntry("attempts", 1)
			.containsEntry("last_error", "The provider refused the number")
			.containsEntry("variables", null);

		this.sms.failFor("+919700000003");
		assertThat(outcomeOf("+919700000003")).containsEntry("status", "PENDING").containsEntry("attempts", 1);
	}

	private Map<String, Object> outcomeOf(String phone) throws Exception {
		String patient = TestFixtures.read(this.fixtures
			.post("/api/v1/patients", this.clinic.receptionist(),
					"{\"fullName\":\"Ravi Kumar\",\"phone\":\"" + phone + "\"}")
			.andExpect(status().isCreated()), "$.id");
		String time = phone.endsWith("3") ? "11:00" : "10:00";
		String appointment = TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(), """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}""".formatted(patient, this.clinic.doctorId(),
				this.clinic.slot(1, time))).andExpect(status().isCreated()), "$.id");
		this.dispatcher.dispatchDue();
		return this.jdbc.queryForMap("select * from notifications where reference_id = uuid_to_bin(?)", appointment);
	}

}
