package com.niva.backend.support;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jayway.jsonpath.JsonPath;
import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.hospital.domain.HospitalRepository;
import com.niva.backend.identity.application.UserAccountService;
import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.security.Role;
import jakarta.servlet.http.Cookie;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Creates hospitals and accounts directly (there is no public registration) and logs in. */
@TestComponent
public class TestFixtures {

	public static final String PASSWORD = "correct-horse-battery";

	private final HospitalRepository hospitals;

	private final UserAccountService accounts;

	private final MockMvc mvc;

	private final StringRedisTemplate redis;

	TestFixtures(HospitalRepository hospitals, UserAccountService accounts, MockMvc mvc, StringRedisTemplate redis) {
		this.hospitals = hospitals;
		this.accounts = accounts;
		this.mvc = mvc;
		this.redis = redis;
	}

	/** As if the last verification code for the number was sent a while ago. */
	public void forgetCooldown(String phone) throws Exception {
		byte[] hash = MessageDigest.getInstance("SHA-256").digest(phone.getBytes(StandardCharsets.UTF_8));
		this.redis.delete("rate-limit:patient-code:cooldown:" + HexFormat.of().formatHex(hash));
	}

	public Hospital hospital() {
		return hospital(ZoneId.of("Asia/Kolkata"));
	}

	private Hospital hospital(ZoneId zone) {
		String code = "h-" + UUID.randomUUID().toString().substring(0, 8);
		return this.hospitals.save(Hospital.create(code, "Hospital " + code, zone, Instant.now()));
	}

	public User user(Role role, UUID hospitalId) {
		return this.accounts.createAccount(uniqueEmail(), PASSWORD, role.name() + " user", role, hospitalId);
	}

	public User platformAdmin() {
		return user(Role.PLATFORM_ADMIN, null);
	}

	public Session login(User user) throws Exception {
		MvcResult result = this.mvc
			.perform(MockMvcRequestBuilders.post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
					{"email":"%s","password":"%s"}""".formatted(user.getEmail(), PASSWORD)))
			.andExpect(status().isOk())
			.andReturn();
		String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
		return new Session(accessToken, result.getResponse().getCookie("niva_refresh"));
	}

	/** A new account with the role, logged in. */
	public Session sessionOf(Role role, UUID hospitalId) throws Exception {
		return login(user(role, hospitalId));
	}

	/** Sends a JSON request, authenticated unless {@code session} is null. */
	public ResultActions call(HttpMethod method, String path, Session session, String json) throws Exception {
		MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, URI.create(path));
		if (session != null) {
			request.header(HttpHeaders.AUTHORIZATION, session.bearer());
		}
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return this.mvc.perform(request);
	}

	public ResultActions get(String path, Session session) throws Exception {
		return call(HttpMethod.GET, path, session, null);
	}

	public ResultActions post(String path, Session session, String json) throws Exception {
		return call(HttpMethod.POST, path, session, json);
	}

	/** Reads one value from a JSON response body. */
	public static <T> T read(ResultActions result, String jsonPath) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), jsonPath);
	}

	/** A hospital with one bookable doctor (30-minute slots, 09:00-17:00 every day) and a patient. */
	public Clinic clinic() throws Exception {
		return clinic(hospital());
	}

	/**
	 * A clinic in a time zone where it is between 12:00 and 13:00 now. For tests with appointments today:
	 * elsewhere, whether a time has passed, or even the day, depends on when the tests run.
	 */
	public Clinic clinicAtNoon() throws Exception {
		int hoursAheadOfUtc = 12 - Instant.now().atOffset(ZoneOffset.UTC).getHour();
		return clinic(hospital(ZoneOffset.ofHours(hoursAheadOfUtc)));
	}

	private Clinic clinic(Hospital hospital) throws Exception {
		Session admin = sessionOf(Role.HOSPITAL_ADMIN, hospital.getId());
		User doctorUser = user(Role.DOCTOR, hospital.getId());
		String departmentId = read(post("/api/v1/departments", admin, "{\"name\":\"Cardiology\"}"), "$.id");
		String doctorId = read(post("/api/v1/doctors", admin, """
				{"departmentId":"%s","userId":"%s","fullName":"Dr. Rao","specialization":"Cardiologist",
				"consultationMinutes":30}""".formatted(departmentId, doctorUser.getId())), "$.id");
		String hours = Arrays.stream(DayOfWeek.values())
			.map(day -> "{\"dayOfWeek\":\"%s\",\"startTime\":\"09:00\",\"endTime\":\"17:00\"}".formatted(day))
			.collect(Collectors.joining(","));
		call(HttpMethod.PUT, "/api/v1/doctors/" + doctorId + "/availability", admin,
				"{\"workingHours\":[" + hours + "]}").andExpect(status().isOk());
		String patientEmail = uniqueEmail();
		String patientId = read(post("/api/v1/patients", admin, """
				{"fullName":"Asha Verma","phone":"9876543210","email":"%s"}""".formatted(patientEmail)), "$.id");
		return new Clinic(hospital, admin, sessionOf(Role.RECEPTIONIST, hospital.getId()), login(doctorUser),
				UUID.fromString(departmentId), UUID.fromString(doctorId), UUID.fromString(patientId), patientEmail);
	}

	public record Clinic(Hospital hospital, Session admin, Session receptionist, Session doctor, UUID departmentId,
			UUID doctorId, UUID patientId, String patientEmail) {

		/** A slot start the given number of days from today, in the hospital's time zone. */
		public Instant slot(int daysAhead, String time) {
			return LocalDate.now(this.hospital.zoneId())
				.plusDays(daysAhead)
				.atTime(LocalTime.parse(time))
				.atZone(this.hospital.zoneId())
				.toInstant();
		}

	}

	public static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}

	public record Session(String accessToken, Cookie refreshCookie) {

		public String bearer() {
			return "Bearer " + this.accessToken;
		}

	}

}
