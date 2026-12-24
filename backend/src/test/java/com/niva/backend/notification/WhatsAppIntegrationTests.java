package com.niva.backend.notification;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.niva.backend.notification.WhatsAppSender.SenderCheck;
import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingSmsSender;
import com.niva.backend.support.RecordingWhatsAppSender;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Patients who opted in get their messages on WhatsApp; when WhatsApp can't deliver, the same message goes by SMS.
 * Staff see the outcome in the outbox, with masked numbers, within their hospital.
 */
@IntegrationTest
class WhatsAppIntegrationTests {

	private static final String WHATSAPP = "/api/v1/messaging/whatsapp";

	private static final String OUTBOX = "/api/v1/messaging/outbox";

	private static final String MY_WHATSAPP = "/api/v1/my-care/whatsapp";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private RecordingWhatsAppSender whatsApp;

	@Autowired
	private RecordingSmsSender sms;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	/** Each booking gets a slot of its own. */
	private int bookings;

	/** Patient ids by phone number: a number belongs to one patient. */
	private final Map<String, String> patients = new HashMap<>();

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
	}

	@AfterEach
	void reset() {
		this.whatsApp.answerChecks(SenderCheck.READY);
	}

	@Test
	void onlyAdminsSetTheNumberAndCheckItLive() throws Exception {
		this.fixtures.get(WHATSAPP, this.clinic.admin())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.provider").value("NOT_LIVE"))
			.andExpect(jsonPath("$.number").doesNotExist());
		this.fixtures.post(WHATSAPP + "/check", this.clinic.admin(), null).andExpect(status().isConflict());
		configure(this.clinic.receptionist(), "+919800000000", true).andExpect(status().isForbidden());
		configure(this.clinic.admin(), "98000", true).andExpect(status().isBadRequest());

		configure(this.clinic.admin(), "+91 98000 00000", true).andExpect(status().isOk())
			.andExpect(jsonPath("$.number").value("+919800000000"))
			.andExpect(jsonPath("$.checkResult").doesNotExist());
		this.whatsApp.answerChecks(SenderCheck.NOT_READY);
		this.fixtures.post(WHATSAPP + "/check", this.clinic.admin(), null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.checkResult").value("NOT_READY"))
			.andExpect(jsonPath("$.checkedAt").exists());
		configure(this.clinic.admin(), "+919800000001", true).andExpect(jsonPath("$.checkResult").doesNotExist());
	}

	@Test
	void patientsOptInAndGetTheirMessagesOnWhatsApp() throws Exception {
		String phone = newPhone();
		Session patient = patient(this.clinic, phone);
		this.fixtures.get(MY_WHATSAPP, patient).andExpect(jsonPath("$.offered").value(false));
		choose(patient, true).andExpect(status().isConflict()); // the hospital doesn't send on WhatsApp

		configure(this.clinic.admin(), "+919800000000", true).andExpect(status().isOk());
		this.fixtures.get(MY_WHATSAPP, patient)
			.andExpect(jsonPath("$.offered").value(true))
			.andExpect(jsonPath("$.optedIn").value(false));
		this.fixtures.call(HttpMethod.PUT, MY_WHATSAPP, patient, "{}").andExpect(status().isBadRequest());
		choose(patient, true).andExpect(status().isOk()).andExpect(jsonPath("$.optedIn").value(true));
		assertThat(this.jdbc.queryForObject("select count(*) from whatsapp_opt_ins where phone_hash like ?",
				Integer.class, "%" + phone.substring(1) + "%"))
			.as("only a hash of the number is kept").isZero();

		Map<String, Object> message = outcomeOf(phone);
		assertThat(message).containsEntry("channel", "WHATSAPP").containsEntry("status", "SENT");
		RecordingWhatsAppSender.Sent sent = this.whatsApp.sentTo(phone);
		assertThat(sent.from()).isEqualTo("+919800000000");
		assertThat(sent.templateId()).isEqualTo("APPOINTMENT_BOOKED");
		assertThat(sent.values()).containsEntry("1", "Ravi Kumar")
			.containsEntry("4", this.clinic.hospital().getName());

		choose(patient, false).andExpect(jsonPath("$.optedIn").value(false));
		assertThat(outcomeOf(phone)).containsEntry("channel", "SMS");
	}

	@Test
	void whatWhatsAppCantDeliverGoesBySms() throws Exception {
		configure(this.clinic.admin(), "+919800000000", true).andExpect(status().isOk());
		String refused = optedIn();
		this.whatsApp.refuse(refused);
		String appointment = book(refused);
		this.dispatcher.dispatchDue(); // WhatsApp gives up, the SMS is queued
		this.dispatcher.dispatchDue();
		Map<String, Object> whatsAppMessage = message(appointment, "WHATSAPP");
		assertThat(whatsAppMessage).containsEntry("status", "FAILED")
			.containsEntry("last_error", "Not reachable on WhatsApp; sent by SMS")
			.containsEntry("variables", null);
		Map<String, Object> smsMessage = message(appointment, "SMS");
		assertThat(smsMessage).containsEntry("status", "SENT");
		assertThat(this.jdbc.queryForObject(
				"select count(*) from notifications where reference_id = uuid_to_bin(?) and fallback_of = uuid_to_bin(?)",
				Integer.class, appointment, whatsAppMessage.get("id")))
			.isOne();
		assertThat(this.sms.sentTo(refused)).contains("Ravi Kumar");

		// After an outage, WhatsApp is tried once more, then the message goes by SMS.
		String failing = optedIn();
		this.whatsApp.failFor(failing);
		String later = book(failing);
		this.dispatcher.dispatchDue();
		assertThat(message(later, "WHATSAPP")).containsEntry("status", "PENDING").containsEntry("attempts", 1);
		this.jdbc.update("update notifications set next_attempt_at = '2000-01-01' where reference_id = uuid_to_bin(?)", later);
		this.dispatcher.dispatchDue();
		this.dispatcher.dispatchDue();
		assertThat(message(later, "WHATSAPP")).containsEntry("status", "FAILED").containsEntry("attempts", 2);
		assertThat(message(later, "SMS")).containsEntry("status", "SENT");

		// Switched off: opted-in numbers get SMS again.
		configure(this.clinic.admin(), "+919800000000", false).andExpect(status().isOk());
		String phone = newPhone();
		assertThat(outcomeOf(phone)).containsEntry("channel", "SMS");
	}

	@Test
	void staffSeeTheOutboxWithMaskedNumbersOfTheirHospitalOnly() throws Exception {
		String phone = newPhone();
		outcomeOf(phone);
		this.fixtures.get(OUTBOX + "?channel=SMS", this.clinic.receptionist())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items", hasSize(1)))
			.andExpect(jsonPath("$.items[0].recipient").value("+91 •••••" + phone.substring(phone.length() - 3)))
			.andExpect(jsonPath("$.items[0].template").value("APPOINTMENT_BOOKED"))
			.andExpect(jsonPath("$.items[0].status").value("SENT"));
		this.fixtures.get(OUTBOX, this.clinic.doctor()).andExpect(status().isForbidden());
		this.fixtures.get(OUTBOX + "?status=FAILED", this.clinic.admin()).andExpect(jsonPath("$.items", hasSize(0)));

		Clinic other = this.fixtures.clinic();
		this.fixtures.get(OUTBOX, other.admin()).andExpect(jsonPath("$.items", hasSize(0)));
		this.fixtures.get(WHATSAPP, other.admin()).andExpect(jsonPath("$.number").doesNotExist());
	}

	@Test
	void anOptInCountsForOneHospitalOnly() throws Exception {
		configure(this.clinic.admin(), "+919800000000", true).andExpect(status().isOk());
		String phone = newPhone();
		choose(patient(this.clinic, phone), true).andExpect(status().isOk());

		Clinic other = this.fixtures.clinic();
		configure(other.admin(), "+919800000002", true).andExpect(status().isOk());
		this.fixtures.get(MY_WHATSAPP, patient(other, phone)).andExpect(jsonPath("$.optedIn").value(false));
	}

	private ResultActions configure(Session as, String number, boolean enabled) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, WHATSAPP, as,
				"{\"number\":\"%s\",\"enabled\":%s}".formatted(number, enabled));
	}

	private ResultActions choose(Session as, boolean optIn) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, MY_WHATSAPP, as, "{\"optIn\":%s}".formatted(optIn));
	}

	private String optedIn() throws Exception {
		String phone = newPhone();
		choose(patient(this.clinic, phone), true).andExpect(status().isOk());
		return phone;
	}

	/** Books for a new patient with the number and delivers the confirmation. */
	private Map<String, Object> outcomeOf(String phone) throws Exception {
		String appointment = book(phone);
		this.dispatcher.dispatchDue();
		return this.jdbc.queryForMap(
				"select channel, status from notifications where reference_id = uuid_to_bin(?) order by created_at desc "
						+ "limit 1",
				appointment);
	}

	/** Books for the patient with the number, who is registered at the first booking. */
	private String book(String phone) throws Exception {
		String patient = this.patients.get(phone);
		if (patient == null) {
			patient = TestFixtures.read(this.fixtures
				.post("/api/v1/patients", this.clinic.receptionist(),
						"{\"fullName\":\"Ravi Kumar\",\"phone\":\"" + phone + "\"}")
				.andExpect(status().isCreated()), "$.id");
			this.patients.put(phone, patient);
		}
		int slot = this.bookings++;
		return TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(), """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}""".formatted(patient, this.clinic.doctorId(),
				this.clinic.slot(1 + slot / 8, "%02d:00".formatted(9 + slot % 8))))
			.andExpect(status().isCreated()), "$.id");
	}

	private Map<String, Object> message(String appointment, String channel) {
		return this.jdbc.queryForMap("select bin_to_uuid(id) as id, status, attempts, last_error, variables "
				+ "from notifications where reference_id = uuid_to_bin(?) and channel = ?", appointment, channel);
	}

	private Session patient(Clinic at, String number) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", at.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		UUID hospital = at.hospital().getId();
		UUID session = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient(number, Language.ENGLISH).getId());
		return new Session(this.tokens.patientToken(hospital, session), null);
	}

	private static String newPhone() {
		return "+9196%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
	}

}
