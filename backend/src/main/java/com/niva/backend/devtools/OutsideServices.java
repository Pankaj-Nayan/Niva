package com.niva.backend.devtools;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * What the backend is set up to use, read from its configuration. A key only counts as set or not: its value never
 * leaves here. The AI services are asked for their health, which names the kind of model or speech provider.
 */
@Component
class OutsideServices {

	private static final Logger log = LoggerFactory.getLogger(OutsideServices.class);

	private final Environment environment;

	private final RestClient http;

	@Autowired
	OutsideServices(Environment environment, RestClient.Builder builder) {
		this(environment, builder.requestFactory(requests()).build());
	}

	OutsideServices(Environment environment, RestClient http) {
		this.environment = environment;
		this.http = http;
	}

	/** HTTP/1.1, because the JDK client would otherwise try an upgrade that uvicorn doesn't support. */
	private static JdkClientHttpRequestFactory requests() {
		HttpClient client = HttpClient.newBuilder()
			.version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(2))
			.build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
		requests.setReadTimeout(Duration.ofSeconds(2));
		return requests;
	}

	List<ServiceStatus> statuses() {
		List<ServiceStatus> found = new ArrayList<>();
		found.add(aiReceptionist());
		found.add(voice());
		found.add(sender("SMS", "Verification codes, and messages when WhatsApp can't deliver",
				"niva.notification.sms-sender", "NIVA_SMS_SENDER", twilio()));
		found.add(sender("WhatsApp", "Confirmations and reminders on WhatsApp", "niva.notification.whatsapp-sender",
				"NIVA_WHATSAPP_SENDER", twilio()));
		found.add(email());
		found.add(telegram());
		found.add(webhooks());
		return found;
	}

	boolean simulators() {
		return this.environment.getProperty("niva.messaging.simulator", Boolean.class, false);
	}

	boolean apiDocs() {
		return this.environment.getProperty("springdoc.api-docs.enabled", Boolean.class, true);
	}

	private ServiceStatus aiReceptionist() {
		String purpose = "Answers patients and staff in the AI receptionist";
		Map<?, ?> health = health(property("niva.receptionist.ai-url"));
		if (health == null) {
			return new ServiceStatus("AI receptionist", purpose, Mode.UNREACHABLE, List.of(),
					"The service doesn't answer. Check NIVA_AI_RECEPTIONIST_URL and that it runs.");
		}
		Object llm = health.get("llm");
		if ("mock".equals(llm)) {
			return new ServiceStatus("AI receptionist", purpose, Mode.SIMULATED, List.of("NIVA_AI_LLM_PROVIDER"),
					"A fixed script answers instead of a language model.");
		}
		return new ServiceStatus("AI receptionist", purpose, Mode.LIVE, List.of(),
				(llm != null) ? "Model provider: " + llm : null);
	}

	private ServiceStatus voice() {
		String purpose = "Calls with the assistant from the patient's browser";
		List<String> missing = missing("NIVA_LIVEKIT_URL", "niva.receptionist.voice.livekit-url",
				"NIVA_LIVEKIT_API_KEY", "niva.receptionist.voice.api-key", "NIVA_LIVEKIT_API_SECRET",
				"niva.receptionist.voice.api-secret");
		if (!StringUtils.hasText(property("niva.receptionist.voice.livekit-url"))) {
			return new ServiceStatus("Voice calls", purpose, Mode.OFF, missing, "Patients can't call.");
		}
		Map<?, ?> health = health(property("niva.receptionist.voice.agent-url"));
		if (health == null) {
			return new ServiceStatus("Voice calls", purpose, Mode.UNREACHABLE, missing,
					"The voice agent doesn't answer. Check NIVA_VOICE_AGENT_URL and that it runs.");
		}
		if ("mock".equals(health.get("speech"))) {
			return new ServiceStatus("Voice calls", purpose, Mode.SIMULATED,
					Stream.concat(missing.stream(), Stream.of("NIVA_VOICE_SPEECH_PROVIDER", "NIVA_VOICE_SARVAM_API_KEY"))
						.toList(),
					"No speech provider: callers type, and the answers are shown as text.");
		}
		return new ServiceStatus("Voice calls", purpose, missing.isEmpty() ? Mode.LIVE : Mode.UNREACHABLE, missing,
				"Speech provider: " + health.get("speech"));
	}

	private ServiceStatus sender(String name, String purpose, String setting, String variable, List<String> twilio) {
		return switch (String.valueOf(property(setting))) {
			case "twilio" -> new ServiceStatus(name, purpose, twilio.isEmpty() ? Mode.LIVE : Mode.UNREACHABLE,
					twilio, "Through Twilio");
			case "log" -> new ServiceStatus(name, purpose, Mode.SIMULATED, List.of(variable),
					"Only written to the log. Development only.");
			default -> new ServiceStatus(name, purpose, Mode.OFF, List.of(variable), "Nothing is sent.");
		};
	}

	private List<String> twilio() {
		List<String> missing = new ArrayList<>(missing("NIVA_TWILIO_ACCOUNT_SID", "niva.notification.twilio.account-sid",
				"NIVA_TWILIO_API_KEY_SID", "niva.notification.twilio.api-key-sid", "NIVA_TWILIO_API_KEY_SECRET",
				"niva.notification.twilio.api-key-secret"));
		if (!StringUtils.hasText(property("niva.notification.twilio.from"))
				&& !StringUtils.hasText(property("niva.notification.twilio.messaging-service-sid"))) {
			missing.add("NIVA_TWILIO_FROM or NIVA_TWILIO_MESSAGING_SERVICE_SID");
		}
		return missing;
	}

	private ServiceStatus email() {
		String purpose = "Invitations, password resets and messages to patients with an email address";
		if ("smtp".equals(property("niva.notification.sender"))) {
			return new ServiceStatus("Email", purpose, Mode.LIVE, missing("NIVA_SMTP_HOST", "spring.mail.host"),
					"Through the mail server " + property("spring.mail.host"));
		}
		return new ServiceStatus("Email", purpose, Mode.SIMULATED, List.of("NIVA_NOTIFICATION_SENDER"),
				"Only written to the log.");
	}

	private ServiceStatus telegram() {
		String purpose = "Patients write to the hospital's bot";
		if ("simulated".equals(property("niva.messaging.telegram-client"))) {
			return new ServiceStatus("Telegram", purpose, Mode.SIMULATED, List.of(),
					"Nothing reaches Telegram. Development only.");
		}
		return new ServiceStatus("Telegram", purpose, Mode.LIVE, List.of(),
				"Each hospital adds its bot under Settings.");
	}

	private ServiceStatus webhooks() {
		String purpose = "Messages patients send on WhatsApp and Telegram, and delivery reports";
		List<String> missing = missing("NIVA_WEBHOOK_BASE_URL", "niva.messaging.webhook-base-url",
				"NIVA_TWILIO_AUTH_TOKEN", "niva.messaging.twilio-auth-token");
		return new ServiceStatus("Incoming messages", purpose,
				StringUtils.hasText(property("niva.messaging.webhook-base-url")) ? Mode.LIVE : Mode.OFF, missing,
				null);
	}

	/** Pairs of variable name and property: the names of those not set. */
	private List<String> missing(String... pairs) {
		List<String> missing = new ArrayList<>();
		for (int i = 0; i < pairs.length; i += 2) {
			if (!StringUtils.hasText(property(pairs[i + 1]))) {
				missing.add(pairs[i]);
			}
		}
		return missing;
	}

	private String property(String name) {
		return this.environment.getProperty(name);
	}

	private Map<?, ?> health(String baseUrl) {
		if (!StringUtils.hasText(baseUrl)) {
			return null;
		}
		try {
			return this.http.get().uri(baseUrl.replaceAll("/+$", "") + "/health").retrieve().body(Map.class);
		}
		catch (RestClientException | IllegalArgumentException ex) {
			log.info("health check failed: {}", ex.getClass().getSimpleName());
			return null;
		}
	}

	enum Mode {

		/** Real messages, model or speech. */
		LIVE,
		/** Works, but nothing real happens: for development and demos. */
		SIMULATED,
		/** Not set up: the feature is not offered. */
		OFF,
		/** Set up, but not working: missing settings or the service doesn't answer. */
		UNREACHABLE

	}

	record ServiceStatus(String name, String purpose, Mode mode, List<String> missingSettings, String detail) {
	}

}
