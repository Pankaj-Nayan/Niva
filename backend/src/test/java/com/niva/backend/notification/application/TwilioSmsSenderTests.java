package com.niva.backend.notification.application;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Collectors;

import com.niva.backend.notification.SmsSender;
import com.niva.backend.notification.SmsSender.NumberRefusedException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
class TwilioSmsSenderTests {

	private static final String ACCOUNT = "AC" + "0".repeat(32);

	private static final String KEY = "SK" + "1".repeat(32);

	private static final String SERVICE = "MG" + "2".repeat(32);

	private static final String PHONE = "+919876543210";

	private HttpServer twilio;

	private int status = 201;

	private String answer = "{\"sid\":\"SM1\",\"status\":\"queued\"}";

	private String path;

	private String authorization;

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
	void sendsTheTextWithTheApiKey() {
		sender("+15005550006", "").send(PHONE, "आपका कोड 123456 है & more", Duration.ofMinutes(5));

		assertThat(this.path).isEqualTo("/2010-04-01/Accounts/" + ACCOUNT + "/Messages.json");
		assertThat(this.authorization).isEqualTo("Basic "
				+ Base64.getEncoder().encodeToString((KEY + ":hidden").getBytes(StandardCharsets.UTF_8)));
		assertThat(this.form).containsExactlyInAnyOrderEntriesOf(Map.of("To", PHONE, "From", "+15005550006", "Body",
				"आपका कोड 123456 है & more", "ValidityPeriod", "300"));
	}

	@Test
	void aMessagingServiceReplacesTheSenderAndTheValidityHasALimit() {
		sender("", SERVICE).send(PHONE, "Hello", Duration.ofDays(2));
		assertThat(this.form).containsEntry("MessagingServiceSid", SERVICE)
			.containsEntry("ValidityPeriod", "36000")
			.doesNotContainKey("From");
	}

	@ParameterizedTest
	@ValueSource(ints = { 21211, 21610, 21614 })
	void aRefusedNumberIsToldApart(int code) {
		answer(400, "{\"code\":" + code + ",\"message\":\"" + PHONE + " is not valid\",\"status\":400}");
		assertThatThrownBy(() -> sender("+15005550006", "").send(PHONE, "Hello", Duration.ofMinutes(5)))
			.isInstanceOf(NumberRefusedException.class);
	}

	@ParameterizedTest
	@CsvSource({ "401, 20003", "429, 20429", "400, 21408", "500, 0", "302, 0" })
	void otherFailuresCanBeTriedAgainAndLeakNothing(int httpStatus, int code, CapturedOutput output) {
		answer(httpStatus, (code == 0) ? "<html>" + PHONE + "</html>"
				: "{\"code\":" + code + ",\"message\":\"to " + PHONE + "\"}");
		assertThatThrownBy(() -> sender("+15005550006", "").send(PHONE, "my secret text", Duration.ofMinutes(5)))
			.isInstanceOf(TwilioSmsSender.TwilioException.class)
			.hasNoCause()
			.message()
			.doesNotContain("98765");
		assertThat(output).doesNotContain("98765", "my secret text", "hidden");
	}

	@Test
	void anUnreachableProviderCountsAsNotSent() {
		SmsSender sender = sender("+15005550006", "");
		this.twilio.stop(0);
		assertThatThrownBy(() -> sender.send(PHONE, "Hello", Duration.ofMinutes(5)))
			.isInstanceOf(TwilioSmsSender.TwilioException.class)
			.hasNoCause();
	}

	@Test
	void itIsActiveOnlyWhenChosenAndChecksItsSettingsAtTheStart() {
		ApplicationContextRunner application = new ApplicationContextRunner().withUserConfiguration(Config.class);
		application.run(context -> assertThat(context).doesNotHaveBean(SmsSender.class));
		ApplicationContextRunner chosen = application.withPropertyValues("niva.notification.sms-sender=twilio",
				"niva.notification.twilio.account-sid=" + ACCOUNT, "niva.notification.twilio.api-key-sid=" + KEY,
				"niva.notification.twilio.api-key-secret=hidden", "niva.notification.twilio.from=NIVAHQ");
		chosen.run(context -> assertThat(context).hasSingleBean(SmsSender.class));
		Map.of("api-key-secret=", "API_KEY_SECRET is not set", "account-sid=SKx", "ACCOUNT_SID must be",
				"messaging-service-sid=" + SERVICE, "either", "from=", "either", "base-url=http://api.example.com", "https")
			.forEach((setting, problem) -> chosen.withPropertyValues("niva.notification.twilio." + setting)
				.run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining(problem)));
	}

	private SmsSender sender(String from, String messagingService) {
		return new TwilioSmsSender(RestClient.builder(),
				new TwilioProperties("http://localhost:" + this.twilio.getAddress().getPort(), ACCOUNT, KEY, "hidden",
						from, messagingService));
	}

	private void answer(int httpStatus, String body) {
		this.status = httpStatus;
		this.answer = body;
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			this.path = exchange.getRequestURI().getPath();
			this.authorization = exchange.getRequestHeaders().getFirst("Authorization");
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			this.form = Arrays.stream(body.split("&"))
				.map(field -> field.split("=", 2))
				.collect(Collectors.toMap(field -> field[0], field -> URLDecoder.decode(field[1], StandardCharsets.UTF_8)));
			byte[] response = this.answer.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", this.answer.startsWith("{") ? "application/json" : "text/html");
			exchange.sendResponseHeaders(this.status, response.length);
			exchange.getResponseBody().write(response);
		}
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(TwilioProperties.class)
	@Import(TwilioSmsSender.class)
	static class Config {

		@Bean
		RestClient.Builder restClientBuilder() {
			return RestClient.builder();
		}

	}

}
