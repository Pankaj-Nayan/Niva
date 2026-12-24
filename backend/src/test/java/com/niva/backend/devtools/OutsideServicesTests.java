package com.niva.backend.devtools;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.niva.backend.devtools.OutsideServices.Mode;
import com.niva.backend.devtools.OutsideServices.ServiceStatus;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OutsideServicesTests {

	private static final String SECRET = "sk-very-secret-value";

	private Map<String, ServiceStatus> statuses(MockEnvironment environment, String aiHealth, String voiceHealth) {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
		server.expect(requestTo("http://ai:8000/health"))
			.andRespond((aiHealth != null) ? withSuccess(aiHealth, MediaType.APPLICATION_JSON)
					: withStatus(HttpStatus.SERVICE_UNAVAILABLE));
		if (voiceHealth != null) {
			server.expect(requestTo("http://voice:8100/health")).andRespond(withSuccess(voiceHealth, MediaType.APPLICATION_JSON));
		}
		List<ServiceStatus> found = new OutsideServices(environment, builder.build()).statuses();
		assertThat(found.toString()).doesNotContain(SECRET);
		return found.stream().collect(Collectors.toMap(ServiceStatus::name, Function.identity()));
	}

	private static MockEnvironment base() {
		return new MockEnvironment().withProperty("niva.receptionist.ai-url", "http://ai:8000/")
			.withProperty("niva.receptionist.voice.agent-url", "http://voice:8100")
			.withProperty("niva.notification.sms-sender", "none")
			.withProperty("niva.notification.whatsapp-sender", "log")
			.withProperty("niva.notification.sender", "log")
			.withProperty("niva.messaging.telegram-client", "simulated");
	}

	@Test
	void aFreshInstallationIsSimulatedOrOffAndNamesWhatToSet() {
		Map<String, ServiceStatus> found = statuses(base(), "{\"status\":\"UP\",\"llm\":\"mock\"}", null);
		assertThat(found.get("AI receptionist").mode()).isEqualTo(Mode.SIMULATED);
		assertThat(found.get("AI receptionist").missingSettings()).containsExactly("NIVA_AI_LLM_PROVIDER");
		assertThat(found.get("Voice calls").mode()).isEqualTo(Mode.OFF);
		assertThat(found.get("Voice calls").missingSettings()).contains("NIVA_LIVEKIT_URL", "NIVA_LIVEKIT_API_SECRET");
		assertThat(found.get("SMS").mode()).isEqualTo(Mode.OFF);
		assertThat(found.get("WhatsApp").mode()).isEqualTo(Mode.SIMULATED);
		assertThat(found.get("Email").mode()).isEqualTo(Mode.SIMULATED);
		assertThat(found.get("Telegram").mode()).isEqualTo(Mode.SIMULATED);
		assertThat(found.get("Incoming messages").missingSettings()).contains("NIVA_WEBHOOK_BASE_URL");
	}

	@Test
	void realServicesAreLiveAndKeysAreNeverShown() {
		MockEnvironment environment = base().withProperty("niva.notification.sms-sender", "twilio")
			.withProperty("niva.notification.twilio.account-sid", "AC1")
			.withProperty("niva.notification.twilio.api-key-sid", "SK1")
			.withProperty("niva.notification.twilio.api-key-secret", SECRET)
			.withProperty("niva.notification.twilio.from", "+15550000000")
			.withProperty("niva.receptionist.voice.livekit-url", "wss://lk.example")
			.withProperty("niva.receptionist.voice.api-key", "key")
			.withProperty("niva.receptionist.voice.api-secret", SECRET);
		Map<String, ServiceStatus> found = statuses(environment, "{\"status\":\"UP\",\"llm\":\"anthropic\"}",
				"{\"status\":\"UP\",\"speech\":\"sarvam\"}");
		assertThat(found.get("AI receptionist").mode()).isEqualTo(Mode.LIVE);
		assertThat(found.get("AI receptionist").detail()).isEqualTo("Model provider: anthropic");
		assertThat(found.get("Voice calls").mode()).isEqualTo(Mode.LIVE);
		assertThat(found.get("SMS").mode()).isEqualTo(Mode.LIVE);
		assertThat(found.get("SMS").missingSettings()).isEmpty();
	}

	@Test
	void aServiceThatDoesNotAnswerIsUnreachable() {
		Map<String, ServiceStatus> found = statuses(base(), null, null);
		assertThat(found.get("AI receptionist").mode()).isEqualTo(Mode.UNREACHABLE);
	}

	@Test
	void twilioWithoutKeysIsNotWorking() {
		Map<String, ServiceStatus> found = statuses(base().withProperty("niva.notification.sms-sender", "twilio"),
				"{\"status\":\"UP\",\"llm\":\"mock\"}", null);
		assertThat(found.get("SMS").mode()).isEqualTo(Mode.UNREACHABLE);
		assertThat(found.get("SMS").missingSettings()).contains("NIVA_TWILIO_ACCOUNT_SID",
				"NIVA_TWILIO_FROM or NIVA_TWILIO_MESSAGING_SERVICE_SID");
	}

}
