package com.niva.backend.appointment;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.niva.backend.appointment.Appointments.BookingResult;
import com.niva.backend.appointment.application.ReminderJob;
import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingNotificationSender;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class AppointmentIntegrationTests {

	private static final String APPOINTMENTS = "/api/v1/appointments";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private Appointments appointments;

	@Autowired
	private ReminderJob reminderJob;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private RecordingNotificationSender sender;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
	}

	@Test
	void bookingTakesTheSlotAndCancellingFreesIt() throws Exception {
		Instant ten = this.clinic.slot(2, "10:00");
		assertThat(freeSlots(2)).hasSize(16).contains(ten.toString());

		String id = TestFixtures.read(book(ten).andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("BOOKED"))
			.andExpect(jsonPath("$.source").value("STAFF"))
			.andExpect(jsonPath("$.patientName").value("Asha Verma"))
			.andExpect(jsonPath("$.departmentName").value("Cardiology"))
			.andExpect(jsonPath("$.endAt").value(ten.plusSeconds(1800).toString())), "$.id");
		assertThat(freeSlots(2)).hasSize(15).doesNotContain(ten.toString());
		book(ten).andExpect(status().isConflict());

		action(id, "cancel", "{\"reason\":\"Feels better\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"));
		assertThat(freeSlots(2)).contains(ten.toString());
		book(ten).andExpect(status().isCreated());
	}

	@Test
	void onlyRealFutureSlotsCanBeBooked() throws Exception {
		book(this.clinic.slot(2, "10:10")).andExpect(status().isConflict());
		book(this.clinic.slot(2, "20:00")).andExpect(status().isConflict());
		book(this.clinic.slot(-1, "10:00")).andExpect(status().isConflict());
		this.fixtures.post(APPOINTMENTS, this.clinic.receptionist(), "{}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.startAt").exists());
	}

	@Test
	void concurrentBookingsOfOneSlotHaveExactlyOneWinner() throws Exception {
		Instant slot = this.clinic.slot(3, "11:00");
		int threads = 8;
		CountDownLatch start = new CountDownLatch(1);
		Callable<Boolean> attempt = () -> {
			start.await();
			try {
				return TenantContext.callAs(TenantScope.hospital(this.clinic.hospital().getId()),
						() -> !this.appointments.book(command(slot, null)).replayed());
			}
			catch (ConflictException ex) {
				return false;
			}
		};
		int winners = 0;
		try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
			List<Future<Boolean>> results = java.util.stream.IntStream.range(0, threads)
				.mapToObj(i -> pool.submit(attempt))
				.toList();
			start.countDown();
			for (Future<Boolean> result : results) {
				winners += result.get() ? 1 : 0;
			}
		}
		assertThat(winners).isEqualTo(1);
		assertThat(this.jdbc.queryForObject(
				"select count(*) from appointments where doctor_id = uuid_to_bin(?) and status = 'BOOKED'",
				Integer.class, this.clinic.doctorId().toString()))
			.isEqualTo(1);
	}

	@Test
	void databaseRejectsADoubleBookingEvenWithoutTheServiceCheck() throws Exception {
		String id = TestFixtures.read(book(this.clinic.slot(2, "09:00")), "$.id");
		assertThatThrownBy(() -> this.jdbc.update("""
				insert into appointments (id, hospital_id, patient_id, doctor_id, department_id, start_at, end_at,
				status, source, created_at, updated_at, version)
				select uuid_to_bin(uuid()), hospital_id, patient_id, doctor_id, department_id, start_at, end_at,
				status, source, created_at, updated_at, 0 from appointments where id = uuid_to_bin(?)""", id))
			.isInstanceOf(DuplicateKeyException.class);
	}

	@Test
	void idempotencyKeyReplaysTheFirstBooking() throws Exception {
		Instant slot = this.clinic.slot(2, "12:00");
		String key = UUID.randomUUID().toString();
		String id = TestFixtures.read(book(slot, key).andExpect(status().isCreated()), "$.id");
		book(slot, key).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
		book(this.clinic.slot(2, "12:30"), key).andExpect(status().isConflict());
		book(slot, "bad key!").andExpect(status().isBadRequest());

		// The key belongs to the hospital: another one can use the same value.
		Clinic other = this.fixtures.clinic();
		BookingResult result = TenantContext.callAs(TenantScope.hospital(other.hospital().getId()),
				() -> this.appointments.book(new BookingCommand(other.patientId(), other.doctorId(),
						other.slot(2, "12:00"), null, AppointmentSource.STAFF, key, null)));
		assertThat(result.replayed()).isFalse();
	}

	@Test
	void reschedulingMovesTheBookingToAFreeSlot() throws Exception {
		Instant from = this.clinic.slot(2, "09:00");
		Instant to = this.clinic.slot(2, "15:00");
		String id = TestFixtures.read(book(from), "$.id");
		book(this.clinic.slot(2, "16:00"));

		reschedule(id, this.clinic.slot(2, "16:00")).andExpect(status().isConflict());
		reschedule(id, to).andExpect(status().isOk()).andExpect(jsonPath("$.startAt").value(to.toString()));
		assertThat(freeSlots(2)).contains(from.toString()).doesNotContain(to.toString());
	}

	@Test
	void statusChangesFollowTheStateMachine() throws Exception {
		String id = TestFixtures.read(book(this.clinic.slot(2, "09:00")), "$.id");
		action(id, "complete", null).andExpect(status().isConflict()); // not started yet
		action(id, "no-show", null).andExpect(status().isConflict());
		startInThePast(id);
		this.fixtures.post(APPOINTMENTS + "/" + id + "/complete", this.clinic.doctor(), null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("COMPLETED"));
		for (String next : List.of("complete", "no-show")) {
			action(id, next, null).andExpect(status().isConflict());
		}
		action(id, "cancel", "{}").andExpect(status().isConflict());
		reschedule(id, this.clinic.slot(2, "10:00")).andExpect(status().isConflict());

		String missed = TestFixtures.read(book(this.clinic.slot(2, "09:30")), "$.id");
		startInThePast(missed);
		action(missed, "no-show", null).andExpect(jsonPath("$.status").value("NO_SHOW"));
	}

	@Test
	void doctorsSeeOnlyTheirOwnAppointmentsAndCannotBook() throws Exception {
		String id = TestFixtures.read(book(this.clinic.slot(2, "09:00")), "$.id");
		String colleagueId = colleague();
		Session colleague = this.fixtures.login(this.colleagueUser);

		list(this.clinic.doctor(), "").andExpect(jsonPath("$.length()").value(1));
		list(this.clinic.receptionist(), "").andExpect(jsonPath("$.length()").value(1));
		list(this.clinic.receptionist(), "&doctorId=" + colleagueId).andExpect(jsonPath("$.length()").value(0));
		// A doctor can't widen the filter to a colleague.
		list(colleague, "&doctorId=" + this.clinic.doctorId()).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(APPOINTMENTS + "/" + id, colleague).andExpect(status().isNotFound());
		this.fixtures.post(APPOINTMENTS + "/" + id + "/complete", colleague, null).andExpect(status().isNotFound());

		this.fixtures.post(APPOINTMENTS, this.clinic.doctor(), bookingBody(this.clinic.slot(2, "10:00")))
			.andExpect(status().isForbidden());
		this.fixtures.post(APPOINTMENTS + "/" + id + "/cancel", this.clinic.doctor(), "{}")
			.andExpect(status().isForbidden());
		list(this.fixtures.login(this.fixtures.platformAdmin()), "").andExpect(status().isForbidden());
	}

	@Test
	void anotherHospitalCannotSeeOrChangeAppointmentsOrBookForeignRecords() throws Exception {
		String id = TestFixtures.read(book(this.clinic.slot(2, "09:00")), "$.id");
		Clinic other = this.fixtures.clinic();

		list(other.receptionist(), "").andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(APPOINTMENTS + "/" + id, other.receptionist()).andExpect(status().isNotFound());
		this.fixtures.post(APPOINTMENTS + "/" + id + "/cancel", other.receptionist(), "{}")
			.andExpect(status().isNotFound());
		this.fixtures.post(APPOINTMENTS + "/" + id + "/reschedule", other.receptionist(),
				"{\"startAt\":\"" + this.clinic.slot(2, "10:00") + "\"}")
			.andExpect(status().isNotFound());
		// Own doctor with a foreign patient, and the other way round.
		this.fixtures.post(APPOINTMENTS, other.receptionist(), body(this.clinic.patientId(), other.doctorId()))
			.andExpect(status().isNotFound());
		this.fixtures.post(APPOINTMENTS, other.receptionist(), body(other.patientId(), this.clinic.doctorId()))
			.andExpect(status().isNotFound());
	}

	@Test
	void changesNotifyThePatientAndRemindersAreSentOnce() throws Exception {
		String id = TestFixtures.read(book(this.clinic.slot(3, "09:00")), "$.id");
		reschedule(id, this.clinic.slot(3, "14:30"));
		this.reminderJob.sendDueReminders(); // not due yet
		this.jdbc.update("update appointments set reminder_due_at = ? where id = uuid_to_bin(?)",
				Timestamp.from(Instant.now().minusSeconds(86_400)), id);
		this.reminderJob.sendDueReminders();
		this.reminderJob.sendDueReminders();
		action(id, "cancel", "{}");
		this.dispatcher.dispatchDue();

		assertThat(this.sender.sentTo(this.clinic.patientEmail())).extracting(message -> message.subject().split(":")[0])
			.hasSize(4)
			.anyMatch(subject -> subject.startsWith("Appointment confirmed"))
			.anyMatch(subject -> subject.startsWith("Appointment moved to"))
			.anyMatch(subject -> subject.startsWith("Reminder"))
			.anyMatch(subject -> subject.startsWith("Appointment cancelled"));
		assertThat(this.sender.sentTo(this.clinic.patientEmail())).anySatisfy(
				message -> assertThat(message.body()).contains("Dr. Rao", "2:30 PM", this.clinic.hospital().getName()));
	}

	@Test
	void appointmentWithinTheReminderLeadGetsNoReminder() throws Exception {
		String id = TestFixtures.read(book(this.clinic.slot(1, "09:00")), "$.id");
		Integer pending = this.jdbc.queryForObject(
				"select count(*) from appointments where id = uuid_to_bin(?) and reminder_due_at < utc_timestamp(6)",
				Integer.class, id);
		assertThat(pending).isZero();
	}

	private com.niva.backend.identity.domain.User colleagueUser;

	private String colleague() throws Exception {
		this.colleagueUser = this.fixtures.user(Role.DOCTOR, this.clinic.hospital().getId());
		return TestFixtures.read(this.fixtures.post("/api/v1/doctors", this.clinic.admin(), """
				{"departmentId":"%s","userId":"%s","fullName":"Dr. Iyer","specialization":"S","consultationMinutes":30}"""
			.formatted(this.clinic.departmentId(), this.colleagueUser.getId())), "$.id");
	}

	private BookingCommand command(Instant startAt, String key) {
		return new BookingCommand(this.clinic.patientId(), this.clinic.doctorId(), startAt, null,
				AppointmentSource.STAFF, key, null);
	}

	private ResultActions book(Instant startAt) throws Exception {
		return this.fixtures.post(APPOINTMENTS, this.clinic.receptionist(), bookingBody(startAt));
	}

	private ResultActions book(Instant startAt, String idempotencyKey) throws Exception {
		return this.mvc.perform(post(APPOINTMENTS).header(HttpHeaders.AUTHORIZATION, this.clinic.receptionist().bearer())
			.header("Idempotency-Key", idempotencyKey)
			.contentType(MediaType.APPLICATION_JSON)
			.content(bookingBody(startAt)));
	}

	private String bookingBody(Instant startAt) {
		return "{\"patientId\":\"%s\",\"doctorId\":\"%s\",\"startAt\":\"%s\"}".formatted(this.clinic.patientId(),
				this.clinic.doctorId(), startAt);
	}

	private String body(UUID patientId, UUID doctorId) {
		return "{\"patientId\":\"%s\",\"doctorId\":\"%s\",\"startAt\":\"%s\"}".formatted(patientId, doctorId,
				this.clinic.slot(2, "11:00"));
	}

	private ResultActions reschedule(String id, Instant startAt) throws Exception {
		return action(id, "reschedule", "{\"startAt\":\"" + startAt + "\"}");
	}

	private ResultActions action(String id, String action, String json) throws Exception {
		return this.fixtures.post(APPOINTMENTS + "/" + id + "/" + action, this.clinic.receptionist(), json);
	}

	private ResultActions list(Session session, String filter) throws Exception {
		java.time.LocalDate today = java.time.LocalDate.now(this.clinic.hospital().zoneId());
		return this.fixtures.get(APPOINTMENTS + "?from=" + today + "&to=" + today.plusDays(7) + filter, session);
	}

	private List<String> freeSlots(int daysAhead) throws Exception {
		java.time.LocalDate day = java.time.LocalDate.now(this.clinic.hospital().zoneId()).plusDays(daysAhead);
		return TestFixtures.read(this.fixtures.get(
				"/api/v1/doctors/" + this.clinic.doctorId() + "/slots?from=" + day + "&to=" + day,
				this.clinic.receptionist()), "$[*].startAt");
	}

	private void startInThePast(String id) {
		this.jdbc.update("update appointments set start_at = start_at - interval 10 day, end_at = end_at - interval 10 day "
				+ "where id = uuid_to_bin(?)", id);
	}

}
