package com.niva.backend.receptionist;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.jayway.jsonpath.JsonPath;
import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.notification.application.TelegramMessaging;
import com.niva.backend.notification.domain.MessagingChannel;
import com.niva.backend.receptionist.application.MessengerConversations;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingSmsSender;
import com.niva.backend.support.RecordingWhatsAppSender;
import com.niva.backend.support.StubAiService;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Patients write to the hospital on WhatsApp and Telegram. Strangers can reach these webhooks, so most of this is
 * about what a forged request, a stranger's number or another hospital can't do.
 */
@IntegrationTest
class MessengerIntegrationTests {

	private static final String BASE_URL = "https://api.niva.test"; // application-test.yml

	private static final String AUTH_TOKEN = "test-auth-token";

	private static final String TWILIO = "/api/v1/webhooks/twilio/whatsapp";

	private static final String TELEGRAM = "/api/v1/messaging/telegram";

	private static final String SIMULATOR = "/api/v1/messaging/simulator";

	private static final String TOOLS = "/api/v1/ai-tools";

	private static final String BOT_TOKEN = "123456:" + "A".repeat(35);

	private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis());

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private StubAiService ai;

	@Autowired
	private RecordingWhatsAppSender whatsApp;

	@Autowired
	private RecordingSmsSender sms;

	@Autowired
	private MessengerConversations conversations;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private TelegramMessaging telegram;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private String hospitalNumber;

	private String phone;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		enableAssistant(this.clinic);
		this.hospitalNumber = "+9170%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
		this.phone = "+9191%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
		this.ai.answer(200, StubAiService.GREETING);
	}

	@Test
	void whatsAppUsersAgreeFirstAndThenTalkToTheAssistant() throws Exception {
		configureWhatsApp(this.clinic, this.hospitalNumber);
		Map<String, String> hello = whatsAppMessage("SM1", "Hello, when is my appointment?");
		this.mvc.perform(twilio(TWILIO, hello, "forged")).andExpect(status().isForbidden());
		this.mvc.perform(twilio(TWILIO, hello, sign(TWILIO, hello)))
			.andExpect(status().isOk())
			.andExpect(content().string("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Response/>"));
		this.conversations.answerDue();
		assertThat(this.whatsApp.textsTo(this.phone)).singleElement()
			.asString()
			.contains(this.clinic.hospital().getName(), "AI", "108", "YES");
		assertThat(this.ai.received()).as("nothing reaches the assistant before the user agreed").isEmpty();

		receiveWhatsApp("SM2", "yes");
		assertThat(this.whatsApp.textsTo(this.phone).getLast()).isEqualTo("Thank you. How can I help you?");
		receiveWhatsApp("SM3", "When is my appointment?");
		assertThat(this.whatsApp.textsTo(this.phone).getLast()).isEqualTo("Hello!");
		String request = this.ai.received().getLast().body();
		assertThat(JsonPath.<String>read(request, "$.verifiedPhone")).isEqualTo(this.phone);

		// Twilio delivers a message again when it doesn't hear back in time: answered once.
		receiveWhatsApp("SM3", "When is my appointment?");
		assertThat(this.whatsApp.textsTo(this.phone)).hasSize(3);
		assertThat(this.jdbc.queryForObject("select count(*) from messenger_inbox where hospital_id = uuid_to_bin(?) "
				+ "and content is not null", Integer.class, this.clinic.hospital().getId().toString()))
			.as("answered messages keep no text")
			.isZero();
		this.fixtures.get("/api/v1/receptionist/sessions", this.clinic.receptionist())
			.andExpect(jsonPath("$.items[0].medium").value("WHATSAPP"))
			.andExpect(jsonPath("$.items[0].callerPhone").value(Masks.phone(this.phone)));

		receiveWhatsApp("SM4", "STOP");
		assertThat(this.whatsApp.textsTo(this.phone).getLast()).startsWith("This assistant won't answer you");
		receiveWhatsApp("SM5", "Are you there?");
		assertThat(this.whatsApp.textsTo(this.phone).getLast()).contains("Reply YES to continue");
		assertThat(this.ai.received()).hasSize(1);
	}

	@Test
	void whenTheAssistantFailsOnWhatsAppStaffTakeTheConversation() throws Exception {
		configureWhatsApp(this.clinic, this.hospitalNumber);
		receiveWhatsApp("SM1", "Hello");
		receiveWhatsApp("SM2", "yes");
		this.ai.answer(503, "{}");
		receiveWhatsApp("SM3", "When is my appointment?");
		assertThat(this.whatsApp.textsTo(this.phone).getLast()).startsWith("The assistant isn't working right now")
			.contains("Someone will call you", "112");
		this.fixtures.get("/api/v1/receptionist/sessions?status=HANDOFF", this.clinic.receptionist())
			.andExpect(jsonPath("$.items[0].medium").value("WHATSAPP"))
			.andExpect(jsonPath("$.items[0].handoffReason").value("The assistant was not available"));

		int asked = this.ai.received().size();
		receiveWhatsApp("SM4", "Hello?");
		assertThat(this.whatsApp.textsTo(this.phone).getLast()).contains("will call you");
		assertThat(this.ai.received()).as("staff have the conversation now").hasSize(asked);
	}

	@Test
	void telegramUsersShareTheirOwnNumberBeforeTheAssistantReachesAppointments() throws Exception {
		this.fixtures.call(HttpMethod.PUT, TELEGRAM, this.clinic.receptionist(), bot(BOT_TOKEN))
			.andExpect(status().isForbidden());
		this.fixtures.call(HttpMethod.PUT, TELEGRAM, this.clinic.admin(), bot("not-a-token"))
			.andExpect(status().isBadRequest());
		configureTelegram(this.clinic).andExpect(jsonPath("$.username").value("simulated_123456_bot"))
			.andExpect(jsonPath("$.live").value(false))
			.andExpect(jsonPath("$.checkResult").value("NOT_LIVE"))
			.andExpect(jsonPath("$.token").doesNotExist());
		MessagingChannel bot = botOf(this.clinic);
		long user = IDS.incrementAndGet();

		this.mvc.perform(telegram(bot.getId(), "wrong", text(user, "/start")))
			.andExpect(status().isForbidden());
		this.mvc.perform(telegram(bot.getId(), bot.getWebhookSecret(), text(user, "/start")))
			.andExpect(status().isNoContent());
		this.conversations.answerDue();
		replies(this.clinic, user).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].asksForContact").value(false));

		receiveTelegram(bot, text(user, "YES"));
		replies(this.clinic, user).andExpect(jsonPath("$[1].text").value(containsString(
				"share your number")))
			.andExpect(jsonPath("$[1].asksForContact").value(true));

		receiveTelegram(bot, text(user, "Where are my appointments?"));
		replies(this.clinic, user).andExpect(jsonPath("$[2].text").value("Hello!"))
			.andExpect(jsonPath("$[2].asksForContact").value(true));
		Session unverified = lastToolToken();
		this.fixtures.post(TOOLS + "/appointments/search", unverified, "{\"phone\":\"" + this.phone + "\"}")
			.andExpect(status().isBadRequest());
		this.fixtures.post(TOOLS + "/callbacks", unverified, "{\"question\":\"Call me\"}")
			.andExpect(status().isBadRequest());

		receiveTelegram(bot, contact(user, user + 1, this.phone)); // somebody else's card
		replies(this.clinic, user).andExpect(jsonPath("$[3].text").value(
				"Please share your own number, with the button below."));
		receiveTelegram(bot, contact(user, user, this.phone.substring(1))); // Telegram leaves out the +
		replies(this.clinic, user).andExpect(jsonPath("$[4].text").value(startsWith(
				"Thank you, your number is confirmed")))
			.andExpect(jsonPath("$[4].asksForContact").value(false));

		receiveTelegram(bot, text(user, "Where are my appointments?"));
		assertThat(JsonPath.<String>read(this.ai.received().getLast().body(), "$.verifiedPhone"))
			.isEqualTo(this.phone);
		this.fixtures.post(TOOLS + "/appointments/search", lastToolToken(), "{\"phone\":\"" + this.phone + "\"}")
			.andExpect(status().isOk());
		// The conversation without a number has ended, and it never had one.
		this.fixtures.post(TOOLS + "/appointments/search", unverified, "{\"phone\":\"" + this.phone + "\"}")
			.andExpect(status().is4xxClientError());
	}

	@Test
	void groupsAndChannelsAreNotConversations() throws Exception {
		configureTelegram(this.clinic).andExpect(status().isOk());
		MessagingChannel bot = botOf(this.clinic);
		long group = IDS.incrementAndGet();
		String update = text(group, "YES").replace("\"type\":\"private\"", "\"type\":\"group\"");
		receiveTelegram(bot, update);
		replies(this.clinic, group).andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void undeliveredWhatsAppMessagesGoBySmsOnce() throws Exception {
		configureWhatsApp(this.clinic, this.hospitalNumber);
		this.fixtures.call(HttpMethod.PUT, "/api/v1/my-care/whatsapp", patient(this.clinic, this.phone),
				"{\"optIn\":true}")
			.andExpect(status().isOk());
		String appointment = book(this.phone);
		this.dispatcher.dispatchDue();
		Map<String, Object> sent = message(appointment, "WHATSAPP");
		assertThat(sent).containsEntry("status", "SENT");
		assertThat(sent.get("variables")).as("kept until WhatsApp reports").isNotNull();
		String path = "/api/v1/webhooks/twilio/status/" + sent.get("id");

		report(path, "sent", null).andExpect(status().isNoContent());
		Map<String, String> undelivered = Map.of("MessageStatus", "undelivered", "ErrorCode", "63024");
		this.mvc.perform(twilio(path, undelivered, sign(TWILIO, undelivered))).andExpect(status().isForbidden());
		report(path, "undelivered", "63024").andExpect(status().isNoContent());
		report(path, "undelivered", "63024").andExpect(status().isNoContent());
		report(path, "delivered", null).andExpect(status().isNoContent());

		assertThat(message(appointment, "WHATSAPP")).containsEntry("status", "FAILED")
			.containsEntry("last_error", "Not delivered on WhatsApp (error 63024); sent by SMS")
			.containsEntry("variables", null);
		this.dispatcher.dispatchDue();
		assertThat(this.jdbc.queryForObject("select count(*) from notifications where reference_id = uuid_to_bin(?) "
				+ "and channel = 'SMS'", Integer.class, appointment))
			.isOne();
		assertThat(this.sms.sentTo(this.phone)).contains("Ravi Kumar");
	}

	@Test
	void anotherHospitalGetsNothingAndANumberTwoHospitalsClaimReachesNeither() throws Exception {
		configureWhatsApp(this.clinic, this.hospitalNumber);
		configureTelegram(this.clinic).andExpect(status().isOk());
		receiveWhatsApp("SM1", "YES");
		receiveWhatsApp("SM2", "Hello");
		assertThat(this.whatsApp.textsTo(this.phone)).hasSize(2);

		Clinic other = this.fixtures.clinic();
		enableAssistant(other);
		this.fixtures.get("/api/v1/receptionist/sessions", other.receptionist())
			.andExpect(jsonPath("$.items", hasSize(0)));
		this.fixtures.get(TELEGRAM, other.admin()).andExpect(jsonPath("$.username").doesNotExist());
		this.fixtures.get(SIMULATOR + "/replies?messenger=TELEGRAM&from=1", other.admin())
			.andExpect(status().isConflict());
		configureTelegram(other).andExpect(status().isOk());
		long user = IDS.incrementAndGet();
		this.mvc.perform(telegram(botOf(this.clinic).getId(), botOf(other).getWebhookSecret(), text(user, "Hi")))
			.andExpect(status().isForbidden());

		// The same number at two hospitals: a message could be read by the wrong one, so neither answers.
		configureWhatsApp(other, this.hospitalNumber);
		receiveWhatsApp("SM3", "Hello again");
		assertThat(this.whatsApp.textsTo(this.phone)).hasSize(2);
	}

	@Test
	void theSimulatorWritesAsAPatientOfTheAdminsHospital() throws Exception {
		this.fixtures.post(SIMULATOR + "/messages", this.clinic.admin(), simulated("WHATSAPP", this.phone, "Hi"))
			.andExpect(status().isConflict()); // WhatsApp isn't switched on
		configureWhatsApp(this.clinic, this.hospitalNumber);
		this.fixtures.post(SIMULATOR + "/messages", this.clinic.receptionist(),
				simulated("WHATSAPP", this.phone, "Hi"))
			.andExpect(status().isForbidden());
		this.fixtures.post(SIMULATOR + "/messages", this.clinic.admin(), simulated("WHATSAPP", "98765", "Hi"))
			.andExpect(status().isBadRequest());
		this.fixtures.post(SIMULATOR + "/messages", this.clinic.admin(), simulated("WHATSAPP", this.phone, "Hi"))
			.andExpect(status().isAccepted());
		this.conversations.answerDue();
		assertThat(this.whatsApp.textsTo(this.phone)).singleElement().asString().contains("YES");
	}

	@Test
	void erasingAPatientErasesTheirChats() throws Exception {
		configureWhatsApp(this.clinic, this.hospitalNumber);
		receiveWhatsApp("SM1", "YES");
		String patientId = TestFixtures.read(this.fixtures
			.post("/api/v1/patients", this.clinic.receptionist(),
					"{\"fullName\":\"Ravi Kumar\",\"phone\":\"" + this.phone + "\"}")
			.andExpect(status().isCreated()), "$.id");
		String path = "/api/v1/patients/" + patientId;
		this.fixtures.get(path + "/export", this.clinic.admin())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.records.messengerChats[0].messenger").value("WHATSAPP"));

		this.fixtures.post(path + "/anonymize", this.clinic.admin(), null).andExpect(status().isNoContent());
		assertThat(this.jdbc.queryForObject("select count(*) from messenger_chats where phone_hash = ?",
				Integer.class, sha256(this.phone)))
			.isZero();
	}

	private void enableAssistant(Clinic at) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", at.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
	}

	private void configureWhatsApp(Clinic at, String number) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/messaging/whatsapp", at.admin(),
				"{\"number\":\"%s\",\"enabled\":true}".formatted(number))
			.andExpect(status().isOk());
	}

	private ResultActions configureTelegram(Clinic at) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, TELEGRAM, at.admin(), bot(BOT_TOKEN)).andExpect(status().isOk());
	}

	private static String bot(String token) {
		return "{\"token\":\"%s\",\"enabled\":true}".formatted(token);
	}

	private MessagingChannel botOf(Clinic at) {
		return TenantContext.callAs(TenantScope.hospital(at.hospital().getId()),
				() -> this.telegram.settings().orElseThrow());
	}

	private Map<String, String> whatsAppMessage(String id, String body) {
		return Map.of("MessageSid", id + "-" + this.phone, "From", "whatsapp:" + this.phone, "To",
				"whatsapp:" + this.hospitalNumber, "Body", body, "WaId", this.phone.substring(1));
	}

	private void receiveWhatsApp(String id, String body) throws Exception {
		Map<String, String> form = whatsAppMessage(id, body);
		this.mvc.perform(twilio(TWILIO, form, sign(TWILIO, form))).andExpect(status().isOk());
		this.conversations.answerDue();
	}

	private ResultActions report(String path, String status, String errorCode) throws Exception {
		Map<String, String> form = (errorCode == null) ? Map.of("MessageStatus", status)
				: Map.of("MessageStatus", status, "ErrorCode", errorCode);
		return this.mvc.perform(twilio(path, form, sign(path, form)));
	}

	private static MockHttpServletRequestBuilder twilio(String path, Map<String, String> form, String signature) {
		MockHttpServletRequestBuilder request = post(path).contentType(MediaType.APPLICATION_FORM_URLENCODED)
			.header("X-Twilio-Signature", signature);
		form.forEach(request::param);
		return request;
	}

	/** As Twilio signs: the public address, then each parameter's name and value, sorted by name. */
	private static String sign(String path, Map<String, String> form) throws Exception {
		StringBuilder data = new StringBuilder(BASE_URL + path);
		new TreeMap<>(form).forEach((name, value) -> data.append(name).append(value));
		Mac mac = Mac.getInstance("HmacSHA1");
		mac.init(new SecretKeySpec(AUTH_TOKEN.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
		return Base64.getEncoder().encodeToString(mac.doFinal(data.toString().getBytes(StandardCharsets.UTF_8)));
	}

	private static MockHttpServletRequestBuilder telegram(UUID channelId, String secret, String update) {
		return post("/api/v1/webhooks/telegram/" + channelId).contentType(MediaType.APPLICATION_JSON)
			.header("X-Telegram-Bot-Api-Secret-Token", secret)
			.content(update);
	}

	private void receiveTelegram(MessagingChannel bot, String update) throws Exception {
		this.mvc.perform(telegram(bot.getId(), bot.getWebhookSecret(), update)).andExpect(status().isNoContent());
		this.conversations.answerDue();
	}

	private static String text(long chat, String text) {
		return message(chat, chat, "\"text\":\"" + text + "\"");
	}

	private static String contact(long chat, long owner, String number) {
		return message(chat, chat,
				"\"contact\":{\"phone_number\":\"%s\",\"first_name\":\"Ravi\",\"user_id\":%d}".formatted(number, owner));
	}

	private static String message(long chat, long from, String content) {
		long id = IDS.incrementAndGet();
		return """
				{"update_id":%d,"message":{"message_id":%d,"date":1766000000,
				"from":{"id":%d,"is_bot":false,"first_name":"Ravi","language_code":"en"},
				"chat":{"id":%d,"type":"private"},%s}}""".formatted(id, id, from, chat, content);
	}

	private ResultActions replies(Clinic at, long chat) throws Exception {
		return this.fixtures.get(SIMULATOR + "/replies?messenger=TELEGRAM&from=" + chat, at.admin())
			.andExpect(status().isOk());
	}

	private static String simulated(String messenger, String from, String text) {
		return "{\"messenger\":\"%s\",\"from\":\"%s\",\"text\":\"%s\"}".formatted(messenger, from, text);
	}

	private Session lastToolToken() {
		return new Session(JsonPath.read(this.ai.received().getLast().body(), "$.toolToken"), null);
	}

	private Session patient(Clinic at, String number) throws Exception {
		UUID hospital = at.hospital().getId();
		UUID session = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient(number, Language.ENGLISH).getId());
		return new Session(this.tokens.patientToken(hospital, session), null);
	}

	private String book(String number) throws Exception {
		String patient = TestFixtures.read(this.fixtures
			.post("/api/v1/patients", this.clinic.receptionist(),
					"{\"fullName\":\"Ravi Kumar\",\"phone\":\"" + number + "\"}")
			.andExpect(status().isCreated()), "$.id");
		return TestFixtures.read(this.fixtures.post("/api/v1/appointments", this.clinic.receptionist(), """
				{"patientId":"%s","doctorId":"%s","startAt":"%s"}""".formatted(patient, this.clinic.doctorId(),
				this.clinic.slot(1, "09:00")))
			.andExpect(status().isCreated()), "$.id");
	}

	private Map<String, Object> message(String appointment, String channel) {
		List<Map<String, Object>> found = this.jdbc.queryForList("select bin_to_uuid(id) as id, status, last_error, "
				+ "variables from notifications where reference_id = uuid_to_bin(?) and channel = ?", appointment,
				channel);
		assertThat(found).hasSize(1);
		return found.getFirst();
	}

	private static String sha256(String value) throws Exception {
		return HexFormat.of()
			.formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
	}

}
