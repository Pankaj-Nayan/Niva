package com.niva.backend.notification.application;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import com.niva.backend.notification.WhatsAppSender;
import com.niva.backend.notification.WhatsAppSender.NotReachableException;
import com.niva.backend.notification.WhatsAppSender.SenderCheck;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.shared.i18n.Language;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
class TwilioWhatsAppSenderTests {

	private static final String ACCOUNT = "AC" + "0".repeat(32);

	private static final String KEY = "SK" + "1".repeat(32);

	private static final String TEMPLATE = "HX" + "a".repeat(32);

	private static final String HOSPITAL = "+919800000000";

	private static final String PHONE = "+919876543210";

	private HttpServer twilio;

	private int status = 201;

	private String answer = "{\"sid\":\"SM1\",\"status\":\"queued\"}";

	private String path;

	private String query;

	private Map<String, String> form;

	@BeforeEach
	void start() throws IOException {
		this.twilio = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		this.twilio.createContext("/", this::handle);
		this.twilio.start();
	}

	@AfterEach
	void stop() {
		this.twilio.stop(0);
	}

	@Test
	void sendsTheApprovedTemplateFromTheHospitalsNumber() {
		sender().send(HOSPITAL, PHONE, TEMPLATE, Map.of("2", "Dr. Rao", "1", "Asha Verma"), null);

		assertThat(this.path).isEqualTo("/2010-04-01/Accounts/" + ACCOUNT + "/Messages.json");
		assertThat(this.form).containsExactlyInAnyOrderEntriesOf(Map.of("From", "whatsapp:" + HOSPITAL, "To",
				"whatsapp:" + PHONE, "ContentSid", TEMPLATE, "ContentVariables",
				"{\"1\":\"Asha Verma\",\"2\":\"Dr. Rao\"}"));
	}

	@Test
	void asksForADeliveryReportWhenNivaCanBeReached() {
		sender("https://api.hospital.example/").send(HOSPITAL, PHONE, TEMPLATE, Map.of("1", "Asha Verma"),
				"/api/v1/webhooks/twilio/status/abc");
		assertThat(this.form).containsEntry("StatusCallback",
				"https://api.hospital.example/api/v1/webhooks/twilio/status/abc");

		sender().send(HOSPITAL, PHONE, TEMPLATE, Map.of("1", "Asha Verma"), "/api/v1/webhooks/twilio/status/abc");
		assertThat(this.form).doesNotContainKey("StatusCallback");
	}

	@Test
	void repliesInAConversationAreFreeText() {
		sender().sendText(HOSPITAL, PHONE, "Your appointment is at 10:30.");
		assertThat(this.form).containsExactlyInAnyOrderEntriesOf(Map.of("From", "whatsapp:" + HOSPITAL, "To",
				"whatsapp:" + PHONE, "Body", "Your appointment is at 10:30."));
	}

	@ParameterizedTest
	@ValueSource(ints = { 21211, 21610, 21614, 63016 })
	void numbersWhatsAppCantReachGoBySms(int code, CapturedOutput output) {
		answer(400, "{\"code\":" + code + ",\"message\":\"to " + PHONE + "\"}");
		assertThatThrownBy(() -> sender().send(HOSPITAL, PHONE, TEMPLATE, Map.of("1", "Asha Verma"), null))
			.isInstanceOf(NotReachableException.class);
		assertThat(output).doesNotContain("98765", "Asha", "hidden");
	}

	@ParameterizedTest
	@CsvSource({ "401, 20003", "429, 20429", "500, 0" })
	void otherFailuresCanBeTriedAgainAndLeakNothing(int httpStatus, int code, CapturedOutput output) {
		answer(httpStatus, (code == 0) ? "<html>" + PHONE + "</html>"
				: "{\"code\":" + code + ",\"message\":\"to " + PHONE + "\"}");
		assertThatThrownBy(() -> sender().send(HOSPITAL, PHONE, TEMPLATE, Map.of("1", "Asha Verma"), null))
			.isInstanceOf(TwilioSmsSender.TwilioException.class)
			.hasNoCause()
			.message()
			.doesNotContain("98765");
		assertThat(output).doesNotContain("98765", "Asha", "hidden");
	}

	@Test
	void checksTheNumberAmongTheAccountsSenders() {
		answer(200, """
				{"senders":[{"sid":"XE1","sender_id":"whatsapp:+919800000001","status":"OFFLINE"},
				{"sid":"XE2","sender_id":"whatsapp:+919800000000","status":"ONLINE"}],"meta":{}}""");
		assertThat(sender().check(HOSPITAL)).isEqualTo(SenderCheck.READY);
		assertThat(this.path).isEqualTo("/v2/Channels/Senders");
		assertThat(this.query).contains("Channel=whatsapp");
		assertThat(sender().check("+919800000001")).isEqualTo(SenderCheck.NOT_READY);
		assertThat(sender().check("+919800000002")).isEqualTo(SenderCheck.NOT_FOUND);

		answer(401, "{\"code\":20003}");
		assertThat(sender().check(HOSPITAL)).isEqualTo(SenderCheck.KEY_REJECTED);
		answer(503, "<html></html>");
		assertThat(sender().check(HOSPITAL)).isEqualTo(SenderCheck.UNREACHABLE);
		WhatsAppSender down = sender();
		this.twilio.stop(0);
		assertThat(down.check(HOSPITAL)).isEqualTo(SenderCheck.UNREACHABLE);
	}

	@Test
	void templatesAreCheckedAtTheStart() {
		WhatsAppProperties properties = new WhatsAppProperties(
				"APPOINTMENT_BOOKED:ENGLISH=" + TEMPLATE + ", APPOINTMENT_BOOKED:HINDI=HX" + "b".repeat(32), 2,
				"https://messaging.twilio.com");
		assertThat(properties.templateId(NotificationTemplate.APPOINTMENT_BOOKED, Language.ENGLISH)).contains(TEMPLATE);
		assertThat(properties.templateId(NotificationTemplate.APPOINTMENT_BOOKED, Language.KANNADA)).isEmpty();
		assertThatThrownBy(() -> new WhatsAppProperties("APPOINTMENT_BOOKED=" + TEMPLATE, 2, "https://x"))
			.hasMessageContaining("TEMPLATE:LANGUAGE")
			.message()
			.doesNotContain(TEMPLATE);
		assertThatThrownBy(() -> new WhatsAppProperties("NO_SUCH:ENGLISH=" + TEMPLATE, 2, "https://x"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theOutboxShowsOnlyEnoughOfARecipient() {
		assertThat(Outbox.mask("+919876543210")).isEqualTo("+91 •••••210");
		assertThat(Outbox.mask("+14155550123")).isEqualTo("+1 •••••123");
		assertThat(Outbox.mask("asha@example.com")).isEqualTo("a•••@example.com");
		assertThat(Outbox.mask("+9112")).isEqualTo("•••");
	}

	private WhatsAppSender sender() {
		return sender("");
	}

	private WhatsAppSender sender(String webhookBaseUrl) {
		String url = "http://localhost:" + this.twilio.getAddress().getPort();
		return new TwilioWhatsAppSender(RestClient.builder(),
				new TwilioProperties(url, ACCOUNT, KEY, "hidden", "", ""), new WhatsAppProperties("", 2, url),
				JsonMapper.builder().build(), new MessagingProperties(webhookBaseUrl, "", "http", false));
	}

	private void answer(int httpStatus, String body) {
		this.status = httpStatus;
		this.answer = body;
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			this.path = exchange.getRequestURI().getPath();
			this.query = exchange.getRequestURI().getQuery();
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			if (!body.isEmpty()) {
				this.form = Arrays.stream(body.split("&"))
					.map(field -> field.split("=", 2))
					.collect(Collectors.toMap(field -> field[0],
							field -> URLDecoder.decode(field[1], StandardCharsets.UTF_8)));
			}
			byte[] response = this.answer.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders()
				.set("Content-Type", this.answer.startsWith("{") ? "application/json" : "text/html");
			exchange.sendResponseHeaders(this.status, response.length);
			exchange.getResponseBody().write(response);
		}
	}

}
