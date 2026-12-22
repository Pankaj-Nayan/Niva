package com.niva.backend.doctor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.identity.InviteTokens;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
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
class DoctorIntegrationTests {

	private static final String DEPARTMENTS = "/api/v1/departments";

	private static final String DOCTORS = "/api/v1/doctors";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private InviteTokens inviteTokens;

	@Autowired
	private UserRepository users;

	private Hospital hospital;

	private Session admin;

	private String departmentId;

	private final LocalDate tomorrow = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1);

	@BeforeEach
	void setUp() throws Exception {
		this.hospital = this.fixtures.hospital();
		this.admin = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.hospital.getId());
		this.departmentId = createDepartment(this.admin, "Cardiology");
	}

	@Test
	void departmentCrud() throws Exception {
		String path = DEPARTMENTS + "/" + this.departmentId;
		this.fixtures.post(DEPARTMENTS, this.admin, "{\"name\":\"cardiology\"}").andExpect(status().isConflict());
		this.fixtures.post(DEPARTMENTS, this.admin, "{\"name\":\" \"}").andExpect(status().isBadRequest());
		put(path, "{\"name\":\"Heart\",\"description\":\"d\",\"active\":false}").andExpect(status().isOk())
			.andExpect(jsonPath("$.active").value(false));
		this.fixtures.call(HttpMethod.DELETE, path, this.admin, null).andExpect(status().isNoContent());
		this.fixtures.get(path, this.admin).andExpect(status().isNotFound());
	}

	@Test
	void departmentInUseCannotBeDeleted() throws Exception {
		createDoctor(null);
		this.fixtures.call(HttpMethod.DELETE, DEPARTMENTS + "/" + this.departmentId, this.admin, null)
			.andExpect(status().isConflict());
	}

	@Test
	void staffCanReadButOnlyAdminsManageAndPlatformAdminsAreKeptOut() throws Exception {
		String doctorId = createDoctor(null);
		for (Role role : List.of(Role.DOCTOR, Role.RECEPTIONIST)) {
			Session session = this.fixtures.sessionOf(role, this.hospital.getId());
			this.fixtures.get(DEPARTMENTS, session).andExpect(status().isOk());
			this.fixtures.get(DOCTORS + "/" + doctorId, session).andExpect(status().isOk());
			this.fixtures.post(DEPARTMENTS, session, "{\"name\":\"X\"}").andExpect(status().isForbidden());
			this.fixtures.post(DOCTORS, session, doctorBody(this.departmentId, null)).andExpect(status().isForbidden());
			this.fixtures.call(HttpMethod.PUT, DOCTORS + "/" + doctorId + "/availability", session,
					"{\"workingHours\":[]}")
				.andExpect(status().isForbidden());
		}
		Session platform = this.fixtures.login(this.fixtures.platformAdmin());
		this.fixtures.get(DEPARTMENTS, platform).andExpect(status().isForbidden());
		this.fixtures.get(DOCTORS, platform).andExpect(status().isForbidden());
	}

	@Test
	void anotherHospitalCannotSeeOrUseDepartmentsAndDoctors() throws Exception {
		String doctorId = createDoctor(null);
		Session other = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.fixtures.hospital().getId());

		this.fixtures.get(DEPARTMENTS, other).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(DOCTORS, other).andExpect(jsonPath("$.length()").value(0));
		this.fixtures.get(DEPARTMENTS + "/" + this.departmentId, other).andExpect(status().isNotFound());
		this.fixtures.get(DOCTORS + "/" + doctorId, other).andExpect(status().isNotFound());
		this.fixtures.get(DOCTORS + "/" + doctorId + "/availability", other).andExpect(status().isNotFound());
		this.fixtures.get(slots(doctorId, this.tomorrow, this.tomorrow), other).andExpect(status().isNotFound());
		this.fixtures.call(HttpMethod.DELETE, DOCTORS + "/" + doctorId, other, null).andExpect(status().isNotFound());
		// A doctor can't be placed into another hospital's department.
		this.fixtures.post(DOCTORS, other, doctorBody(this.departmentId, null)).andExpect(status().isBadRequest());
	}

	@Test
	void profileLinksOnlyToAnUnlinkedDoctorAccountOfTheSameHospital() throws Exception {
		User account = this.fixtures.user(Role.DOCTOR, this.hospital.getId());
		User receptionist = this.fixtures.user(Role.RECEPTIONIST, this.hospital.getId());
		User foreign = this.fixtures.user(Role.DOCTOR, this.fixtures.hospital().getId());

		String doctorId = createDoctor(account.getId());
		this.fixtures.get(DOCTORS + "/me", this.fixtures.login(account)).andExpect(jsonPath("$.id").value(doctorId));

		this.fixtures.post(DOCTORS, this.admin, doctorBody(this.departmentId, account.getId()))
			.andExpect(status().isConflict());
		for (User wrong : List.of(receptionist, foreign)) {
			this.fixtures.post(DOCTORS, this.admin, doctorBody(this.departmentId, wrong.getId()))
				.andExpect(status().isBadRequest());
		}
	}

	@Test
	void slotsFollowWeeklyHoursAndExceptions() throws Exception {
		String doctorId = createDoctor(null);
		setHours(doctorId, "09:00", "11:00").andExpect(status().isOk());
		this.fixtures.get(slots(doctorId, this.tomorrow, this.tomorrow), this.admin)
			.andExpect(jsonPath("$.length()").value(4));

		ResultActions partial = this.fixtures.post(DOCTORS + "/" + doctorId + "/exceptions", this.admin, """
				{"kind":"TIME_OFF","startDate":"%1$s","endDate":"%1$s","startTime":"09:00","endTime":"10:00"}"""
			.formatted(this.tomorrow));
		partial.andExpect(status().isCreated()).andExpect(jsonPath("$.allDay").value(false));
		this.fixtures.get(slots(doctorId, this.tomorrow, this.tomorrow), this.admin)
			.andExpect(jsonPath("$.length()").value(2));

		this.fixtures.call(HttpMethod.DELETE,
				DOCTORS + "/" + doctorId + "/exceptions/" + TestFixtures.read(partial, "$.id"), this.admin, null)
			.andExpect(status().isNoContent());
		this.fixtures.post(DOCTORS + "/" + doctorId + "/exceptions", this.admin, """
				{"kind":"TIME_OFF","startDate":"%s","endDate":"%s","reason":"Leave"}""".formatted(this.tomorrow,
				this.tomorrow.plusDays(1)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.startDate").value(this.tomorrow.toString())) // dates aren't shifted by time zones
			.andExpect(jsonPath("$.allDay").value(true));
		this.fixtures.get(slots(doctorId, this.tomorrow, this.tomorrow.plusDays(2)), this.admin)
			.andExpect(jsonPath("$.length()").value(4));
	}

	@Test
	void pastSlotsAndInactiveDoctorsOfferNothing() throws Exception {
		String doctorId = createDoctor(null);
		setHours(doctorId, "09:00", "11:00");
		this.fixtures.get(slots(doctorId, this.tomorrow.minusDays(5), this.tomorrow.minusDays(2)), this.admin)
			.andExpect(jsonPath("$.length()").value(0));
		put(DOCTORS + "/" + doctorId, """
				{"departmentId":"%s","fullName":"Dr. Rao","specialization":"Cardiology","consultationMinutes":30,
				"active":false}""".formatted(this.departmentId)).andExpect(status().isOk());
		this.fixtures.get(slots(doctorId, this.tomorrow, this.tomorrow), this.admin)
			.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void invalidSchedulesAndRangesAreRejected() throws Exception {
		String doctorId = createDoctor(null);
		setHours(doctorId, "11:00", "09:00").andExpect(status().isBadRequest());
		put(DOCTORS + "/" + doctorId + "/availability", """
				{"workingHours":[{"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"11:00"},
				{"dayOfWeek":"MONDAY","startTime":"10:00","endTime":"12:00"}]}""").andExpect(status().isBadRequest());
		this.fixtures.get(slots(doctorId, this.tomorrow, this.tomorrow.plusDays(31)), this.admin)
			.andExpect(status().isBadRequest());
		this.fixtures.get(slots(doctorId, this.tomorrow, this.tomorrow.minusDays(1)), this.admin)
			.andExpect(status().isBadRequest());
	}

	@Test
	void invitedDoctorGetsAProfileInTheDepartment() throws Exception {
		String email = TestFixtures.uniqueEmail();
		String inviteId = TestFixtures.read(this.fixtures.post("/api/v1/invites", this.admin, """
				{"email":"%s","role":"DOCTOR","departmentId":"%s"}""".formatted(email, this.departmentId))
			.andExpect(status().isCreated()), "$.id");
		String token = TenantContext
			.callAs(TenantScope.hospital(this.hospital.getId()), () -> this.inviteTokens.issue(UUID.fromString(inviteId)))
			.orElseThrow();
		this.fixtures.post("/api/v1/invites/accept", null, """
				{"token":"%s","displayName":"Dr. Iyer","password":"%s"}""".formatted(token, TestFixtures.PASSWORD))
			.andExpect(status().isCreated());

		Session doctor = this.fixtures.login(this.users.findByEmail(email).orElseThrow());
		this.fixtures.get(DOCTORS + "/me", doctor)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fullName").value("Dr. Iyer"))
			.andExpect(jsonPath("$.departmentId").value(this.departmentId));
	}

	@Test
	void inviteRejectsAnotherHospitalsDepartment() throws Exception {
		Session other = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.fixtures.hospital().getId());
		this.fixtures.post("/api/v1/invites", other, """
				{"email":"%s","role":"DOCTOR","departmentId":"%s"}""".formatted(TestFixtures.uniqueEmail(),
				this.departmentId))
			.andExpect(status().isBadRequest());
	}

	@Test
	void slotsOverlapOnlyWhenTheyShareTime() {
		Slot booked = new Slot(java.time.Instant.parse("2027-01-04T10:00:00Z"),
				java.time.Instant.parse("2027-01-04T10:30:00Z"));
		assertThat(booked.overlaps(new Slot(booked.endAt(), booked.endAt().plusSeconds(60)))).isFalse();
		assertThat(booked.overlaps(new Slot(booked.startAt().plusSeconds(60), booked.endAt()))).isTrue();
	}

	private String createDepartment(Session session, String name) throws Exception {
		return TestFixtures.read(this.fixtures.post(DEPARTMENTS, session, "{\"name\":\"" + name + "\"}")
			.andExpect(status().isCreated()), "$.id");
	}

	private String createDoctor(UUID userId) throws Exception {
		return TestFixtures.read(this.fixtures.post(DOCTORS, this.admin, doctorBody(this.departmentId, userId))
			.andExpect(status().isCreated()), "$.id");
	}

	private static String doctorBody(String departmentId, UUID userId) {
		return """
				{"departmentId":"%s","userId":%s,"fullName":"Dr. Rao","specialization":"Cardiology",
				"consultationMinutes":30}""".formatted(departmentId, (userId != null) ? "\"" + userId + "\"" : "null");
	}

	private ResultActions setHours(String doctorId, String start, String end) throws Exception {
		String everyDay = java.util.Arrays.stream(java.time.DayOfWeek.values())
			.map(day -> "{\"dayOfWeek\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\"}".formatted(day, start, end))
			.collect(java.util.stream.Collectors.joining(","));
		return put(DOCTORS + "/" + doctorId + "/availability", "{\"workingHours\":[" + everyDay + "]}");
	}

	private ResultActions put(String path, String json) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, path, this.admin, json);
	}

	private static String slots(String doctorId, LocalDate from, LocalDate to) {
		return DOCTORS + "/" + doctorId + "/slots?from=" + from + "&to=" + to;
	}

}
