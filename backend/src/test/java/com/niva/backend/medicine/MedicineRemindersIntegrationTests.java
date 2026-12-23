package com.niva.backend.medicine;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.security.Role;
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
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Doctors and nurses enter what a patient was told to take; the patient and their family see it and mark
 * doses, within one hospital.
 */
@IntegrationTest
class MedicineRemindersIntegrationTests {

	private static final String REMINDERS = "/api/v1/medicine-reminders";

	private static final String MY_CARE = "/api/v1/my-care";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private Session nurse;

	private String phone;

	private String holder;

	private String child;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.nurse = this.fixtures.sessionOf(Role.NURSE, this.clinic.hospital().getId());
		this.phone = newPhone();
		this.holder = TestFixtures.read(this.fixtures
			.post("/api/v1/patients", this.clinic.receptionist(),
					"{\"fullName\":\"Meera Iyer\",\"phone\":\"%s\"}".formatted(this.phone))
			.andExpect(status().isCreated()), "$.id");
		this.child = TestFixtures.read(this.fixtures
			.post("/api/v1/patients/" + this.holder + "/family", this.clinic.receptionist(),
					"{\"fullName\":\"Anu Iyer\",\"relationship\":\"CHILD\",\"consent\":true}")
			.andExpect(status().isCreated()), "$.id");
	}

	@Test
	void doctorsAndNursesEnterRemindersThatThePatientSeesAndMarks() throws Exception {
		this.fixtures.post(REMINDERS + "/patients/lookup", this.nurse, "{\"phone\":\"%s\"}".formatted(this.phone))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].fullName", contains("Meera Iyer", "Anu Iyer")))
			.andExpect(jsonPath("$[1].relationship").value("CHILD"));

		ZonedDateTime now = now();
		LocalTime due = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
		String reminder = TestFixtures.read(add(this.clinic.doctor(), this.child, due, now.toLocalDate(), 5)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.medicine").value("Amoxicillin 250 mg"))
			.andExpect(jsonPath("$.createdByName").isNotEmpty())
			.andExpect(jsonPath("$.stopped").value(false)), "$.id");
		assertThat(this.jdbc.queryForObject("select medicine from medicine_reminders where id = uuid_to_bin(?)",
				String.class, reminder))
			.doesNotContain("Amoxicillin");

		Session family = patient(this.phone);
		String dueAt = now.toLocalDate().atTime(due).atZone(now.getZone()).toInstant().toString();
		this.fixtures.get(MY_CARE + "/medicines", family)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.timeZone").value(now.getZone().getId()))
			.andExpect(jsonPath("$.reminders[0].patientName").value("Anu Iyer"))
			.andExpect(jsonPath("$.reminders[0].instructions").value("1 tablet after food"))
			.andExpect(jsonPath("$.reminders[0].doses[0].dueAt").value(dueAt))
			.andExpect(jsonPath("$.reminders[0].doses[0].takenAt").isEmpty());

		taken(family, reminder, dueAt).andExpect(status().isNoContent());
		taken(family, reminder, dueAt).andExpect(status().isNoContent()); // repeating changes nothing
		taken(family, reminder, now.toInstant().plus(3, ChronoUnit.MINUTES).toString())
			.andExpect(status().isBadRequest()); // no such dose
		this.fixtures.get(REMINDERS + "?patientId=" + this.child, this.nurse)
			.andExpect(jsonPath("$[0].doses[*].dueAt", contains(dueAt)))
			.andExpect(jsonPath("$[0].doses[0].takenAt").isNotEmpty());

		this.fixtures.post(REMINDERS + "/" + reminder + "/stop", this.nurse, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.stopped").value(true));
		this.fixtures.get(MY_CARE + "/medicines", family).andExpect(jsonPath("$.reminders", hasSize(0)));
		taken(family, reminder, dueAt).andExpect(status().isBadRequest());
	}

	@Test
	void onlyDoctorsAndNursesSeeOrEnterReminders() throws Exception {
		LocalDate today = now().toLocalDate();
		for (Session session : new Session[] { this.clinic.admin(), this.clinic.receptionist() }) {
			add(session, this.holder, LocalTime.of(8, 0), today, 1).andExpect(status().isForbidden());
			this.fixtures.get(REMINDERS + "?patientId=" + this.holder, session).andExpect(status().isForbidden());
		}
		// A patient's token isn't a staff login at all.
		Session patient = patient(this.phone);
		add(patient, this.holder, LocalTime.of(8, 0), today, 1).andExpect(status().isUnauthorized());
		this.fixtures.get(REMINDERS + "?patientId=" + this.holder, patient).andExpect(status().isUnauthorized());
	}

	@Test
	void remindersStayWithinLimits() throws Exception {
		LocalDate today = now().toLocalDate();
		add(this.nurse, this.holder, LocalTime.of(8, 0), today.minusDays(1), 1).andExpect(status().isBadRequest());
		add(this.nurse, this.holder, LocalTime.of(8, 0), today, 400).andExpect(status().isBadRequest());
		this.fixtures.post(REMINDERS, this.nurse, """
				{"patientId":"%s","medicine":"A","times":[],"startDate":"%s","endDate":"%s"}"""
			.formatted(this.holder, today, today)).andExpect(status().isBadRequest());
		for (int i = 0; i < MedicineReminders.MAX_CURRENT; i++) {
			add(this.nurse, this.holder, LocalTime.of(8, 0), today, 1).andExpect(status().isCreated());
		}
		add(this.nurse, this.holder, LocalTime.of(8, 0), today, 1).andExpect(status().isConflict());
	}

	@Test
	void otherHospitalsAndOtherNumbersSeeNothing() throws Exception {
		ZonedDateTime now = now();
		LocalTime due = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
		String reminder = TestFixtures.read(add(this.nurse, this.holder, due, now.toLocalDate(), 1)
			.andExpect(status().isCreated()), "$.id");
		String dueAt = now.toLocalDate().atTime(due).atZone(now.getZone()).toInstant().toString();

		Clinic other = this.fixtures.clinic();
		Session otherNurse = this.fixtures.sessionOf(Role.NURSE, other.hospital().getId());
		this.fixtures.get(REMINDERS + "?patientId=" + this.holder, otherNurse).andExpect(status().isNotFound());
		add(otherNurse, this.holder, due, now.toLocalDate(), 1).andExpect(status().isNotFound());
		this.fixtures.post(REMINDERS + "/" + reminder + "/stop", otherNurse, null).andExpect(status().isNotFound());
		this.fixtures.post(REMINDERS + "/patients/lookup", otherNurse, "{\"phone\":\"%s\"}".formatted(this.phone))
			.andExpect(jsonPath("$", hasSize(0)));

		Session stranger = patient(newPhone());
		this.fixtures.get(MY_CARE + "/medicines", stranger).andExpect(jsonPath("$.reminders", hasSize(0)));
		taken(stranger, reminder, dueAt).andExpect(status().isNotFound());
	}

	@Test
	void patientsGetAndEraseTheirReminders() throws Exception {
		add(this.nurse, this.child, LocalTime.of(8, 0), now().toLocalDate(), 3).andExpect(status().isCreated());
		String path = "/api/v1/patients/" + this.child;
		this.fixtures.get(path + "/export", this.clinic.admin())
			.andExpect(status().isOk())
			.andExpect(content().string(containsString("Amoxicillin 250 mg")));
		this.fixtures.post(path + "/anonymize", this.clinic.admin(), null).andExpect(status().isNoContent());
		assertThat(this.jdbc.queryForObject(
				"select count(*) from medicine_reminders where patient_id = uuid_to_bin(?)", Integer.class, this.child))
			.isZero();
	}

	private ResultActions add(Session as, String patientId, LocalTime time, LocalDate start, int days)
			throws Exception {
		return this.fixtures.post(REMINDERS, as, """
				{"patientId":"%s","medicine":"Amoxicillin 250 mg","instructions":"1 tablet after food",\
				"times":["%s"],"startDate":"%s","endDate":"%s"}"""
			.formatted(patientId, time.truncatedTo(ChronoUnit.MINUTES), start, start.plusDays(days - 1)));
	}

	private ResultActions taken(Session as, String reminderId, String dueAt) throws Exception {
		return this.fixtures.post(MY_CARE + "/medicines/" + reminderId + "/taken", as,
				"{\"dueAt\":\"%s\"}".formatted(dueAt));
	}

	private ZonedDateTime now() {
		return ZonedDateTime.now(ZoneId.of(this.clinic.hospital().getTimeZone()));
	}

	private Session patient(String number) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", this.clinic.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		UUID hospital = this.clinic.hospital().getId();
		UUID session = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient(number, Language.ENGLISH).getId());
		return new Session(this.tokens.patientToken(hospital, session), null);
	}

	private static String newPhone() {
		return "+9194%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
	}

}
