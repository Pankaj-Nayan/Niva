package com.niva.backend.appointment;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class QueueIntegrationTests {

	private static final String QUEUE = "/api/v1/queue";

	private static final String APPOINTMENTS = "/api/v1/appointments/";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private DayQueue queue;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private Session staff;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinicAtNoon();
		this.staff = this.clinic.receptionist();
	}

	@Test
	void numbersFollowTheAppointmentsAndLaterBookingsGetTheNextOne() throws Exception {
		String eleven = today("11:00");
		String nine = today("09:00");
		tokens().andExpect(jsonPath("$[*].number").value(contains(1, 2)))
			.andExpect(jsonPath("$[*].appointmentId").value(contains(nine, eleven)))
			.andExpect(jsonPath("$[*].ahead").value(contains(0, 1)));

		String ten = today("10:00"); // called before eleven all the same
		tokens().andExpect(jsonPath("$[*].number").value(contains(1, 3, 2)))
			.andExpect(jsonPath("$[*].appointmentId").value(contains(nine, ten, eleven)))
			.andExpect(jsonPath("$[*].ahead").value(contains(0, 1, 2)));
	}

	@Test
	void callingAndCompletingMovesTheQueueOn() throws Exception {
		String first = today("23:50"); // not started yet, but the doctor may be early
		String second = today("23:55");
		this.fixtures.post(APPOINTMENTS + first + "/complete", this.staff, null).andExpect(status().isConflict());
		next().andExpect(status().isOk())
			.andExpect(jsonPath("$.appointmentId").value(first))
			.andExpect(jsonPath("$.status").value("CALLED"));
		tokens().andExpect(jsonPath("$[*].status").value(contains("CALLED", "WAITING")))
			.andExpect(jsonPath("$[1].ahead").value(0));

		this.fixtures.post(APPOINTMENTS + first + "/complete", this.staff, null).andExpect(status().isOk());
		tokens().andExpect(jsonPath("$[0].status").value("DONE"));
		call(first, this.staff).andExpect(status().isConflict());

		call(second, this.clinic.doctor()).andExpect(status().isOk());
		call(second, this.clinic.doctor()).andExpect(status().isOk()); // again
		next().andExpect(status().isConflict());
	}

	@Test
	void cancelledNoShowAndMovedPatientsLeaveTheQueue() throws Exception {
		String cancelled = today("00:00");
		String missing = today("00:01");
		String moved = today("23:55");
		tokens().andExpect(jsonPath("$.length()").value(3));
		call(moved, this.staff).andExpect(status().isOk());
		this.fixtures.post(APPOINTMENTS + cancelled + "/cancel", this.staff, "{}").andExpect(status().isOk());
		this.fixtures.post(APPOINTMENTS + missing + "/no-show", this.staff, null).andExpect(status().isOk());
		this.fixtures
			.post(APPOINTMENTS + moved + "/reschedule", this.staff,
					"{\"startAt\":\"" + this.clinic.slot(2, "09:00") + "\"}")
			.andExpect(status().isOk());
		tokens().andExpect(jsonPath("$.length()").value(0));
		assertThat(this.jdbc.queryForObject("select count(*) from queue_tokens where appointment_id = uuid_to_bin(?)",
				Integer.class, moved))
			.isZero();
		call(moved, this.staff).andExpect(status().isConflict()); // not today
	}

	@Test
	void twoStaffCallingAtOnceCallTwoPatients() throws Exception {
		today("09:00");
		today("09:30");
		UUID user = this.jdbc.queryForObject(
				"select bin_to_uuid(id) from identity_users where hospital_id = uuid_to_bin(?) limit 1", UUID.class,
				this.clinic.hospital().getId().toString());
		Callable<UUID> caller = () -> TenantContext.callAs(TenantScope.hospital(this.clinic.hospital().getId()),
				() -> this.queue.callNext(this.clinic.doctorId(), user).appointmentId());
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Future<UUID>> called = pool.invokeAll(List.of(caller, caller));
			assertThat(called.get(0).get()).isNotEqualTo(called.get(1).get());
		}
	}

	@Test
	void doctorsAndOtherHospitalsReachOnlyTheirOwnQueue() throws Exception {
		String id = today("09:00");
		Clinic other = this.fixtures.clinic();
		this.fixtures.get(QUEUE, other.admin()).andExpect(jsonPath("$.length()").value(0));
		call(id, other.admin()).andExpect(status().isNotFound());
		this.fixtures.post(QUEUE + "/doctors/" + this.clinic.doctorId() + "/next", other.admin(), null)
			.andExpect(status().isNotFound());

		Session colleague = this.fixtures.sessionOf(Role.DOCTOR, this.clinic.hospital().getId());
		this.fixtures.get(QUEUE, colleague).andExpect(status().isNotFound()); // has no doctor profile
		call(id, colleague).andExpect(status().isNotFound());
		this.fixtures.get(QUEUE, this.clinic.doctor()).andExpect(jsonPath("$.length()").value(1));
		this.fixtures.get(QUEUE, this.fixtures.login(this.fixtures.platformAdmin())).andExpect(status().isForbidden());
		this.fixtures.get(QUEUE, null).andExpect(status().isUnauthorized());
	}

	private int booked;

	/** Books on another day and moves it to today, because times that have passed can't be booked. */
	private String today(String time) throws Exception {
		Instant slot = this.clinic.slot(3, "09:00").plusSeconds(1800L * this.booked++);
		String id = TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.staff, """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}""".formatted(this.clinic.patientId(),
				this.clinic.doctorId(), slot)).andExpect(status().isCreated()), "$.id");
		Instant start = this.clinic.slot(0, time);
		this.jdbc.update("update appointments set start_at = ?, end_at = ? where id = uuid_to_bin(?)", utc(start),
				utc(start.plusSeconds(60)), id);
		return id;
	}

	private static LocalDateTime utc(Instant instant) {
		return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

	private ResultActions tokens() throws Exception {
		return this.fixtures.get(QUEUE, this.staff).andExpect(status().isOk());
	}

	private ResultActions next() throws Exception {
		return this.fixtures.post(QUEUE + "/doctors/" + this.clinic.doctorId() + "/next", this.staff, null);
	}

	private ResultActions call(String appointmentId, Session session) throws Exception {
		return this.fixtures.post(QUEUE + "/appointments/" + appointmentId + "/call", session, null);
	}

}
