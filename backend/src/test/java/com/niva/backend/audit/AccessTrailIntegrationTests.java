package com.niva.backend.audit;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.crypto.Encryption;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class AccessTrailIntegrationTests {

	private static final String LOG = "/api/v1/access-log";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Encryption encryption;

	@Autowired
	private AccessTrail trail;

	@Autowired
	private AccessLogCleanup cleanup;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	private Clinic clinic;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
	}

	@Test
	void viewsAndChangesOfAPatientAreRecordedWithWhoDidThem() throws Exception {
		String path = "/api/v1/patients/" + this.clinic.patientId();
		this.fixtures.get(path, this.clinic.receptionist()).andExpect(status().isOk());
		this.fixtures.call(HttpMethod.PUT, path, this.clinic.admin(), "{\"fullName\":\"Asha V\",\"phone\":\"9876543210\"}")
			.andExpect(status().isOk());

		log("patientId=" + this.clinic.patientId()).andExpect(jsonPath("$.totalItems").value(3))
			.andExpect(jsonPath("$.items[0].action").value("CHANGED"))
			.andExpect(jsonPath("$.items[0].actorName").value("HOSPITAL_ADMIN user"))
			.andExpect(jsonPath("$.items[1].action").value("VIEWED"))
			.andExpect(jsonPath("$.items[1].actorType").value("STAFF"))
			.andExpect(jsonPath("$.items[1].actorName").value("RECEPTIONIST user"))
			.andExpect(jsonPath("$.items[1].patientName").value("Asha V"))
			.andExpect(jsonPath("$.items[1].correlationId").isNotEmpty())
			.andExpect(jsonPath("$.items[2].action").value("CREATED"));
	}

	@Test
	void everyWayToAnAppointmentIsRecorded() throws Exception {
		Session desk = this.clinic.receptionist();
		String id = TestFixtures.read(this.fixtures.post("/api/v1/appointments", desk, """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}""".formatted(this.clinic.patientId(),
				this.clinic.doctorId(), this.clinic.slot(1, "10:00"))), "$.id");
		String path = "/api/v1/appointments/" + id;
		this.fixtures.get(path, this.clinic.doctor()).andExpect(status().isOk());
		String day = this.clinic.slot(1, "10:00").toString().substring(0, 10);
		this.fixtures.get("/api/v1/appointments?from=" + day + "&to=" + day, desk).andExpect(status().isOk());
		this.fixtures.post(path + "/reschedule", desk, "{\"startAt\":\"" + this.clinic.slot(1, "11:00") + "\"}")
			.andExpect(status().isOk());
		this.fixtures.post(path + "/cancel", desk, "{\"reason\":\"secret illness\"}").andExpect(status().isOk());

		assertThat(actions(id)).containsExactlyInAnyOrder("STAFF BOOKED", "STAFF VIEWED", "STAFF VIEWED", "STAFF MOVED",
				"STAFF CANCELLED");
		List<Map<String, Object>> entries = this.jdbc
			.queryForList("select * from access_log where record_id = uuid_to_bin(?)", id);
		// Checked separately: a random id can contain the digits of a phone number.
		entries.forEach(entry -> UUID.fromString((String) entry.remove("correlation_id")));
		assertThat(entries).flatExtracting(Map::values)
			.filteredOn(String.class::isInstance)
			.isNotEmpty()
			.allSatisfy(text -> assertThat((String) text).doesNotContain("secret", "Asha", "98765"));
	}

	@Test
	void calledCompletedAndMissedAppointmentsAreRecorded() throws Exception {
		this.clinic = this.fixtures.clinicAtNoon();
		String first = bookedToday("10:00", "00:00");
		String second = bookedToday("11:00", "00:01");
		this.fixtures.post("/api/v1/queue/appointments/" + first + "/call", this.clinic.doctor(), null)
			.andExpect(status().isOk());
		this.fixtures.post("/api/v1/appointments/" + first + "/complete", this.clinic.doctor(), null)
			.andExpect(status().isOk());
		this.fixtures.post("/api/v1/appointments/" + second + "/no-show", this.clinic.receptionist(), null)
			.andExpect(status().isOk());
		assertThat(actions(first)).contains("STAFF CALLED", "STAFF COMPLETED");
		assertThat(actions(second)).contains("STAFF NO_SHOW");
	}

	@Test
	void searchingRecordsEachPatientShownOncePerHour() throws Exception {
		for (int i = 0; i < 3; i++) {
			this.fixtures.post("/api/v1/patients/search", this.clinic.receptionist(), "{\"query\":\"Asha\"}")
				.andExpect(jsonPath("$.items.length()").value(1));
		}
		this.fixtures.post("/api/v1/patients/search", this.clinic.receptionist(), "{\"query\":\"Nobody\"}");
		// The clock may pass a full hour in between.
		assertThat(actions(this.clinic.patientId().toString()).stream().filter("STAFF VIEWED"::equals).count())
			.isBetween(1L, 2L);
		this.fixtures.post("/api/v1/patients/search", this.clinic.admin(), "{}");
		log("action=VIEWED&patientId=" + this.clinic.patientId())
			.andExpect(jsonPath("$.items[0].actorName").value("HOSPITAL_ADMIN user"))
			.andExpect(jsonPath("$.items[1].actorName").value("RECEPTIONIST user"));
	}

	@Test
	void patientsAndTheAssistantAreToldApartFromStaff() throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", this.clinic.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		UUID hospital = this.clinic.hospital().getId();
		UUID session = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient("+919876543210", Language.ENGLISH).getId());
		String booking = "\"doctorId\":\"%s\",\"startAt\":\"%s\"}";
		String byPatient = TestFixtures.read(this.fixtures.post("/api/v1/my-care/appointments",
				new Session(this.tokens.patientToken(hospital, session), null),
				"{" + booking.formatted(this.clinic.doctorId(), this.clinic.slot(1, "09:00"))), "$.id");
		String byAssistant = TestFixtures.read(this.mvc.perform(MockMvcRequestBuilders.post("/api/v1/ai-tools/appointments")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + this.tokens.toolToken(hospital, session))
			.header("Idempotency-Key", UUID.randomUUID().toString())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"patientId\":\"" + this.clinic.patientId() + "\","
					+ booking.formatted(this.clinic.doctorId(), this.clinic.slot(1, "12:00")))), "$.id");
		assertThat(actions(byPatient)).containsExactly("PATIENT BOOKED");
		assertThat(actions(byAssistant)).containsExactly("AI_RECEPTIONIST BOOKED");
		log("actorId=" + session).andExpect(jsonPath("$.totalItems").value(2))
			.andExpect(jsonPath("$.items[0].actorName").isEmpty());

		this.fixtures.get("/api/v1/receptionist/sessions/" + session, this.clinic.receptionist())
			.andExpect(status().isOk());
		assertThat(actions(session.toString())).containsExactly("STAFF VIEWED");
	}

	@Test
	void closingAConversationOrCallbackAlsoShowsThePhoneNumber() throws Exception {
		UUID hospital = this.clinic.hospital().getId();
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", this.clinic.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		UUID ended = conversation(hospital, "+919876543211");
		this.fixtures.post("/api/v1/receptionist/sessions/" + ended + "/end", this.clinic.receptionist(), null)
			.andExpect(status().isOk());
		assertThat(actions(ended.toString())).containsExactly("STAFF VIEWED");

		UUID asked = conversation(hospital, "+919876543212");
		UUID callback = UUID.randomUUID();
		this.jdbc.update("""
				insert into receptionist_callbacks (id, hospital_id, session_id, phone, language, question, status,
					created_at, version)
				values (uuid_to_bin(?), uuid_to_bin(?), uuid_to_bin(?), '+919876543212', 'ENGLISH', ?, 'OPEN',
					utc_timestamp(6), 0)""", callback.toString(), hospital.toString(), asked.toString(),
				this.encryption.encrypt("Parking?", "receptionist_callbacks.question"));
		this.fixtures.post("/api/v1/receptionist/callbacks/" + callback + "/close", this.clinic.receptionist(), null)
			.andExpect(status().isOk());
		assertThat(actions(asked.toString())).containsExactly("STAFF VIEWED");
	}

	@Test
	void onlyAdminsOfTheHospitalCanReadIt() throws Exception {
		for (Session other : new Session[] { this.clinic.receptionist(), this.clinic.doctor() }) {
			this.fixtures.get(LOG, other).andExpect(status().isForbidden());
		}
		this.fixtures.get(LOG, null).andExpect(status().isUnauthorized());
		Clinic stranger = this.fixtures.clinic();
		this.fixtures.get(LOG + "?patientId=" + this.clinic.patientId(), stranger.admin())
			.andExpect(jsonPath("$.totalItems").value(0));
		log("from=2026-01-02T00:00:00Z&to=2026-01-01T00:00:00Z").andExpect(status().isBadRequest());
	}

	@Test
	void aChangeThatFailsLeavesNoEntry() throws Exception {
		long before = count();
		this.fixtures.post("/api/v1/patients", this.clinic.admin(), "{\"fullName\":\"Twin\",\"phone\":\"9876543210\"}")
			.andExpect(status().isConflict());
		assertThat(count()).isEqualTo(before);
		TenantContext.runAs(TenantScope.hospital(this.clinic.hospital().getId()),
				() -> assertThatThrownBy(() -> this.trail.changed(AccessAction.CHANGED,
						AccessedRecord.patient(this.clinic.patientId())))
					.hasMessageContaining("transaction"));
	}

	@Test
	void entriesAreDeletedAfterAYear() {
		UUID patient = this.clinic.patientId();
		this.jdbc.update("update access_log set created_at = ? where patient_id = uuid_to_bin(?)",
				LocalDateTime.ofInstant(Instant.now().minus(364, ChronoUnit.DAYS), ZoneOffset.UTC), patient.toString());
		this.cleanup.deleteExpired();
		assertThat(actions(patient.toString())).isNotEmpty();
		this.jdbc.update("update access_log set created_at = ? where patient_id = uuid_to_bin(?)",
				LocalDateTime.ofInstant(Instant.now().minus(366, ChronoUnit.DAYS), ZoneOffset.UTC), patient.toString());
		this.cleanup.deleteExpired();
		assertThat(actions(patient.toString())).isEmpty();
	}

	private String bookedToday(String slot, String time) throws Exception {
		String id = TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(), """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}""".formatted(this.clinic.patientId(),
				this.clinic.doctorId(), this.clinic.slot(1, slot))), "$.id");
		LocalDateTime start = LocalDateTime.ofInstant(this.clinic.slot(0, time), ZoneOffset.UTC);
		this.jdbc.update("update appointments set start_at = ?, end_at = ? where id = uuid_to_bin(?)", start,
				start.plusSeconds(60), id);
		return id;
	}

	private UUID conversation(UUID hospital, String phone) {
		return TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient(phone, Language.ENGLISH).getId());
	}

	private List<String> actions(String recordId) {
		return this.jdbc.queryForList(
				"select concat(actor_type, ' ', action) from access_log where record_id = uuid_to_bin(?)", String.class,
				recordId);
	}

	private long count() {
		return this.jdbc.queryForObject("select count(*) from access_log where hospital_id = uuid_to_bin(?)", Long.class,
				this.clinic.hospital().getId().toString());
	}

	private ResultActions log(String query) throws Exception {
		return this.fixtures.get(LOG + "?" + query, this.clinic.admin());
	}

}
