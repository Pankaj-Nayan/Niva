package com.niva.backend.receptionist;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.privacy.Masks;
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
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** How the token is obtained is tested in {@link PatientChatIntegrationTests}. */
@IntegrationTest
class MyCareIntegrationTests {

	private static final String MINE = "/api/v1/my-care/appointments";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private NotificationDispatcher dispatcher;

	private Clinic clinic;

	private String phone;

	private Session patient;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		openToPatients(this.clinic, true);
		this.phone = newPhone();
		this.patient = patient(this.clinic, this.phone);
	}

	@Test
	void newPatientBooksMovesAndCancels() throws Exception {
		mine().andExpect(status().isOk())
			.andExpect(jsonPath("$.patientName").isEmpty())
			.andExpect(jsonPath("$.timeZone").value("Asia/Kolkata"))
			.andExpect(jsonPath("$.upcoming.length()").value(0));
		this.fixtures.get("/api/v1/my-care/doctors", this.patient)
			.andExpect(jsonPath("$[0].name").value("Dr. Rao"))
			.andExpect(jsonPath("$[0].department").value("Cardiology"));
		Instant ten = this.clinic.slot(2, "10:00");
		String day = ten.toString().substring(0, 10);
		this.fixtures
			.get("/api/v1/my-care/doctors/" + this.clinic.doctorId() + "/slots?from=" + day + "&to=" + day, this.patient)
			.andExpect(jsonPath("$[2].startAt").value(ten.toString()));

		book(this.patient, ten, null).andExpect(status().isBadRequest()); // a name is needed
		String id = TestFixtures.read(book(this.patient, ten, "Ravi Kumar").andExpect(status().isOk()), "$.id");
		mine().andExpect(jsonPath("$.patientName").value("Ravi Kumar"))
			.andExpect(jsonPath("$.phone").value(Masks.phone(this.phone))) // masked, for the profile
			.andExpect(jsonPath("$.upcoming[0].id").value(id))
			.andExpect(jsonPath("$.upcoming[0].token").isEmpty()); // only on the day
		this.fixtures.get("/api/v1/appointments/" + id, this.clinic.receptionist())
			.andExpect(jsonPath("$.source").value("PATIENT"));

		Instant eleven = this.clinic.slot(2, "11:00");
		move(this.patient, id, eleven).andExpect(status().isNoContent());
		mine().andExpect(jsonPath("$.upcoming[0].startAt").value(eleven.toString()));
		cancel(this.patient, id).andExpect(status().isNoContent());
		mine().andExpect(jsonPath("$.upcoming.length()").value(0))
			.andExpect(jsonPath("$.past[0].status").value("CANCELLED"));
		cancel(this.patient, id).andExpect(status().isConflict());
	}

	@Test
	void appointmentsOfOthersDontExist() throws Exception {
		String id = TestFixtures.read(book(this.patient, this.clinic.slot(2, "10:00"), "Ravi"), "$.id");
		Clinic other = this.fixtures.clinic();
		openToPatients(other, true);
		String patientId = TestFixtures.read(
				this.fixtures.get("/api/v1/appointments/" + id, this.clinic.receptionist()), "$.patientId");
		String samePhone = TestFixtures.read(this.fixtures.post("/api/v1/patients/" + patientId + "/reveal",
				this.clinic.receptionist(), "{\"reason\":\"OTHER\"}"), "$.contactPhone");
		for (Session stranger : new Session[] { patient(this.clinic, newPhone()), patient(this.clinic, "+919876543210"),
				patient(other, samePhone) }) {
			this.fixtures.get(MINE, stranger).andExpect(jsonPath("$.upcoming.length()").value(0));
			move(stranger, id, this.clinic.slot(2, "11:00")).andExpect(status().isNotFound());
			cancel(stranger, id).andExpect(status().isNotFound());
		}
		mine().andExpect(jsonPath("$.upcoming[0].status").value("BOOKED"));
		book(patient(other, newPhone()), this.clinic.slot(2, "12:00"), "Ravi").andExpect(status().isNotFound());
	}

	@Test
	void onlyAPatientTokenOpensIt() throws Exception {
		this.fixtures.get(MINE, null).andExpect(status().isUnauthorized());
		this.fixtures.get(MINE, this.clinic.admin()).andExpect(status().isUnauthorized());
		UUID hospital = this.clinic.hospital().getId();
		UUID staffChat = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.start(userId(), Language.ENGLISH).getId());
		this.fixtures.get(MINE, new Session(this.tokens.toolToken(hospital, staffChat), null))
			.andExpect(status().isUnauthorized());
		this.fixtures.get(MINE, new Session(this.tokens.patientToken(hospital, staffChat), null))
			.andExpect(status().isNotFound()); // a conversation of staff has no verified number
	}

	@Test
	void accessEndsWithTheSessionOrWhenTheHospitalClosesIt() throws Exception {
		openToPatients(this.clinic, false);
		mine().andExpect(status().isConflict());
		openToPatients(this.clinic, true);
		mine().andExpect(status().isOk());
		this.fixtures.post("/api/v1/patient-chat/end", this.patient, null).andExpect(status().isNoContent());
		mine().andExpect(status().isConflict());
		book(this.patient, this.clinic.slot(2, "10:00"), "Ravi").andExpect(status().isConflict());
	}

	@Test
	void repeatedBookingCountsOnceAndNobodyCanTakeAllTimes() throws Exception {
		Instant first = this.clinic.slot(2, "09:00");
		String id = null;
		for (int i = 0; i < 5; i++) {
			id = TestFixtures.read(book(this.patient, first.plusSeconds(1800L * i), "Ravi", "key-" + i)
				.andExpect(status().isOk()), "$.id");
		}
		book(this.patient, first.plusSeconds(1800L * 4), "Ravi", "key-4").andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(id));
		Instant sixth = first.plusSeconds(1800L * 5);
		book(this.patient, sixth, "Ravi", "key-5").andExpect(status().isConflict());
		mine().andExpect(jsonPath("$.upcoming.length()").value(5));
		book(patient(this.clinic, newPhone()), sixth, "Asha", "key-4").andExpect(status().isOk()); // free, and own keys
	}

	@Test
	void bookingsAtTheSameTimeCannotExceedTheLimit() throws Exception {
		for (int i = 0; i < 4; i++) {
			book(this.patient, this.clinic.slot(2, "09:00").plusSeconds(1800L * i), "Ravi").andExpect(status().isOk());
		}
		// Another doctor each, so that the doctors' own locks don't put them in order.
		List<Callable<Integer>> attempts = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			String doctor = anotherDoctor("Dr. " + i);
			attempts.add(() -> book(this.patient, doctor, this.clinic.slot(3, "10:00"), "Ravi", UUID.randomUUID().toString())
				.andReturn()
				.getResponse()
				.getStatus());
		}
		try (ExecutorService executor = Executors.newFixedThreadPool(attempts.size())) {
			List<Integer> results = executor.invokeAll(attempts).stream().map(Future::resultNow).toList();
			assertThat(results).containsOnlyOnce(200).filteredOn(status -> status == 409).hasSize(5);
		}
		mine().andExpect(jsonPath("$.upcoming.length()").value(5));
	}

	@Test
	void changesAreLimitedPerNumberNotPerSession() throws Exception {
		for (int i = 0; i < 20; i++) {
			cancel(this.patient, UUID.randomUUID().toString()).andExpect(status().isNotFound());
		}
		cancel(this.patient, UUID.randomUUID().toString()).andExpect(status().isTooManyRequests());
		mine().andExpect(status().isOk());
		Session again = patient(this.clinic, this.phone);
		cancel(again, UUID.randomUUID().toString()).andExpect(status().isTooManyRequests());
		cancel(patient(this.clinic, newPhone()), UUID.randomUUID().toString()).andExpect(status().isNotFound());
	}

	@Test
	void thePatientSeesWhatTheHospitalSentAndNothingSentToOthers() throws Exception {
		messages(this.patient).andExpect(status().isOk()).andExpect(jsonPath("$.appointments.length()").value(0));
		String first = TestFixtures
			.read(book(this.patient, this.clinic.slot(2, "10:00"), "Ravi Kumar").andExpect(status().isOk()), "$.id");
		String second = TestFixtures
			.read(book(this.patient, this.clinic.slot(3, "10:00"), null).andExpect(status().isOk()), "$.id");
		this.dispatcher.dispatchDue();
		cancel(this.patient, first).andExpect(status().isNoContent());

		messages(this.patient).andExpect(jsonPath("$.timeZone").value("Asia/Kolkata"))
			.andExpect(jsonPath("$.appointments[*].id").value(contains(first, second)))
			.andExpect(jsonPath("$.appointments[0].status").value("CANCELLED"))
			.andExpect(jsonPath("$.appointments[0].doctorName").value("Dr. Rao"))
			.andExpect(jsonPath("$.appointments[0].messages[*].kind").value(contains("BOOKED", "CANCELLED")))
			.andExpect(jsonPath("$.appointments[0].messages[*].outcome").value(contains("SENT", "WAITING")))
			.andExpect(jsonPath("$.appointments[1].messages[0].channel").value("SMS"));

		messages(patient(this.clinic, newPhone())).andExpect(jsonPath("$.appointments.length()").value(0));
		Clinic other = this.fixtures.clinic();
		openToPatients(other, true);
		messages(patient(other, this.phone)).andExpect(jsonPath("$.appointments.length()").value(0));
		messages(this.clinic.receptionist()).andExpect(status().isUnauthorized());
	}

	@Test
	void onTheDayThePatientSeesTheTokenAndHowManyAreAhead() throws Exception {
		this.clinic = this.fixtures.clinicAtNoon();
		openToPatients(this.clinic, true);
		this.patient = patient(this.clinic, this.phone);
		String before = TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(), """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}""".formatted(this.clinic.patientId(),
				this.clinic.doctorId(), this.clinic.slot(2, "09:00"))), "$.id");
		String mine = TestFixtures.read(book(this.patient, this.clinic.slot(2, "10:00"), "Ravi"), "$.id");
		moveToToday(before, "00:00");
		moveToToday(mine, "00:01"); // its time has passed, but the patient is still waiting
		mine().andExpect(jsonPath("$.upcoming[0].token.number").value(2))
			.andExpect(jsonPath("$.upcoming[0].token.status").value("WAITING"))
			.andExpect(jsonPath("$.upcoming[0].token.ahead").value(1));
		cancel(this.patient, mine).andExpect(status().isConflict()); // too late

		this.fixtures.post("/api/v1/queue/appointments/" + mine + "/call", this.clinic.doctor(), null)
			.andExpect(status().isOk());
		mine().andExpect(jsonPath("$.upcoming[0].token.status").value("CALLED"));
		this.fixtures.post("/api/v1/appointments/" + mine + "/complete", this.clinic.doctor(), null)
			.andExpect(status().isOk());
		mine().andExpect(jsonPath("$.upcoming.length()").value(0))
			.andExpect(jsonPath("$.past[0].token.status").value("DONE"));
	}

	private Session patient(Clinic at, String phone) {
		UUID hospital = at.hospital().getId();
		UUID session = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient(phone, Language.KANNADA).getId());
		return new Session(this.tokens.patientToken(hospital, session), null);
	}

	private UUID userId() {
		return this.jdbc.queryForObject(
				"select bin_to_uuid(id) from identity_users where hospital_id = uuid_to_bin(?) limit 1", UUID.class,
				this.clinic.hospital().getId().toString());
	}

	private ResultActions messages(Session as) throws Exception {
		return this.fixtures.get("/api/v1/my-care/messages", as);
	}

	private ResultActions mine() throws Exception {
		return this.fixtures.get(MINE, this.patient);
	}

	private ResultActions book(Session as, Instant startAt, String name) throws Exception {
		return book(as, startAt, name, UUID.randomUUID().toString());
	}

	private ResultActions book(Session as, Instant startAt, String name, String key) throws Exception {
		return book(as, this.clinic.doctorId().toString(), startAt, name, key);
	}

	private String anotherDoctor(String name) throws Exception {
		String id = TestFixtures.read(this.fixtures.post("/api/v1/doctors", this.clinic.admin(), """
				{"departmentId":"%s","fullName":"%s","specialization":"Cardiologist","consultationMinutes":30}"""
			.formatted(this.clinic.departmentId(), name)), "$.id");
		String hours = Arrays.stream(DayOfWeek.values())
			.map(day -> "{\"dayOfWeek\":\"%s\",\"startTime\":\"09:00\",\"endTime\":\"17:00\"}".formatted(day))
			.collect(Collectors.joining(","));
		this.fixtures.call(HttpMethod.PUT, "/api/v1/doctors/" + id + "/availability", this.clinic.admin(),
				"{\"workingHours\":[" + hours + "]}").andExpect(status().isOk());
		return id;
	}

	private ResultActions book(Session as, String doctor, Instant startAt, String name, String key) throws Exception {
		return this.mvc.perform(MockMvcRequestBuilders.post(MINE)
			.header(HttpHeaders.AUTHORIZATION, as.bearer())
			.header("Idempotency-Key", key)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"doctorId\":\"%s\",\"startAt\":\"%s\"%s}".formatted(doctor, startAt,
					(name != null) ? ",\"fullName\":\"" + name + "\"" : "")));
	}

	private ResultActions move(Session as, String id, Instant startAt) throws Exception {
		return this.fixtures.post(MINE + "/" + id + "/reschedule", as, "{\"startAt\":\"" + startAt + "\"}");
	}

	private ResultActions cancel(Session as, String id) throws Exception {
		return this.fixtures.post(MINE + "/" + id + "/cancel", as, null);
	}

	private void moveToToday(String id, String time) {
		LocalDateTime start = LocalDateTime.ofInstant(this.clinic.slot(0, time), ZoneOffset.UTC);
		assertThat(this.jdbc.update("update appointments set start_at = ?, end_at = ? where id = uuid_to_bin(?)", start,
				start.plusSeconds(60), id))
			.isEqualTo(1);
	}

	private void openToPatients(Clinic at, boolean open) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", at.admin(),
				"{\"enabled\":true,\"widgetEnabled\":%s,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}"
					.formatted(open))
			.andExpect(status().isOk());
	}

	private static String newPhone() {
		return "+9192%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
	}

}
