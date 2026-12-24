package com.niva.backend.notification.application;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.niva.backend.notification.WhatsAppSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends approved templates through Twilio's Messages API, from the hospital's WhatsApp number, with the platform's
 * Twilio account. Success means that Twilio accepted the message, not that it arrived.
 * @see <a href="https://www.twilio.com/docs/content/send-templates-created-with-the-content-template-builder">Sending
 *     templates</a>
 * @see <a href="https://www.twilio.com/docs/whatsapp/api/senders">Senders API</a>
 */
@Component
@ConditionalOnProperty(name = "niva.notification.whatsapp-sender", havingValue = "twilio")
class TwilioWhatsAppSender implements WhatsAppSender {

	private static final Logger log = LoggerFactory.getLogger(TwilioWhatsAppSender.class);

	/**
	 * Trying again won't help, SMS might: invalid number, opted out, not a mobile number, outside the messaging
	 * window. Other errors are tried again, then the message goes by SMS anyway.
	 */
	private static final Set<Integer> NOT_REACHABLE = Set.of(21211, 21610, 21614, 63016);

	private static final Set<String> SENDING = Set.of("ONLINE", "ONLINE:UPDATING");

	private final RestClient messages;

	private final RestClient senders;

	private final TwilioProperties twilio;

	private final JsonMapper jsonMapper;

	private final MessagingProperties messaging;

	TwilioWhatsAppSender(RestClient.Builder builder, TwilioProperties twilio, WhatsAppProperties whatsApp,
			JsonMapper jsonMapper, MessagingProperties messaging) {
		this.messaging = messaging;
		twilio.validateAccount();
		if (!TwilioProperties.isAllowedAddress(whatsApp.twilioMessagingUrl())) {
			throw new IllegalStateException("Twilio: the messaging address must start with https://");
		}
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
		requests.setReadTimeout(Duration.ofSeconds(10));
		RestClient.Builder authenticated = builder.clone()
			.requestFactory(requests)
			.defaultHeaders(headers -> headers.setBasicAuth(twilio.apiKeySid(), twilio.apiKeySecret()));
		this.messages = authenticated.clone().baseUrl(twilio.baseUrl()).build();
		this.senders = authenticated.clone().baseUrl(whatsApp.twilioMessagingUrl()).build();
		this.twilio = twilio;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public void send(String from, String to, String templateId, Map<String, String> values, String reportPath) {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("From", "whatsapp:" + from);
		form.add("To", "whatsapp:" + to);
		form.add("ContentSid", templateId);
		form.add("ContentVariables", this.jsonMapper.writeValueAsString(new TreeMap<>(values)));
		if (reportPath != null && this.messaging.receivesWebhooks()) {
			form.add("StatusCallback", this.messaging.webhookUrl(reportPath));
		}
		post(form);
	}

	@Override
	public void sendText(String from, String to, String text) {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("From", "whatsapp:" + from);
		form.add("To", "whatsapp:" + to);
		form.add("Body", text);
		post(form);
	}

	private void post(MultiValueMap<String, String> form) {
		try {
			this.messages.post()
				.uri("/2010-04-01/Accounts/{account}/Messages.json", this.twilio.accountSid())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.accept(MediaType.APPLICATION_JSON)
				.body(form)
				.retrieve()
				.toBodilessEntity();
		}
		catch (RestClientResponseException ex) {
			int code = errorCode(ex);
			// Never with the exception or its text: Twilio's answers quote the number.
			log.warn("Twilio rejected a WhatsApp message: HTTP {}, error {}", ex.getStatusCode().value(), code);
			if (NOT_REACHABLE.contains(code)) {
				throw new NotReachableException();
			}
			throw new TwilioSmsSender.TwilioException("Twilio error " + code);
		}
		catch (RestClientException ex) {
			throw new TwilioSmsSender.TwilioException("Twilio could not be reached");
		}
	}

	/** Looks through the account's WhatsApp senders; the first 100 are enough for one platform. */
	@Override
	public SenderCheck check(String from) {
		JsonNode answer;
		try {
			answer = this.senders.get()
				.uri("/v2/Channels/Senders?Channel=whatsapp&PageSize=100")
				.accept(MediaType.APPLICATION_JSON)
				.retrieve()
				.body(JsonNode.class);
		}
		catch (RestClientResponseException ex) {
			log.warn("Twilio refused to list WhatsApp senders: HTTP {}", ex.getStatusCode().value());
			return (ex.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)
					|| ex.getStatusCode().isSameCodeAs(HttpStatus.FORBIDDEN)) ? SenderCheck.KEY_REJECTED
							: SenderCheck.UNREACHABLE;
		}
		catch (RestClientException ex) {
			return SenderCheck.UNREACHABLE;
		}
		String wanted = "whatsapp:" + from;
		for (JsonNode list : (answer != null) ? answer : this.jsonMapper.createObjectNode()) {
			if (!list.isArray()) {
				continue;
			}
			for (JsonNode sender : list) {
				if (wanted.equals(sender.path("sender_id").asString(""))) {
					return SENDING.contains(sender.path("status").asString("")) ? SenderCheck.READY
							: SenderCheck.NOT_READY;
				}
			}
		}
		return SenderCheck.NOT_FOUND;
	}

	@Override
	public boolean isLive() {
		return true;
	}

	/** @return 0 if the answer has none, for example because it came from a proxy */
	private static int errorCode(RestClientResponseException answer) {
		try {
			TwilioError error = answer.getResponseBodyAs(TwilioError.class);
			return (error != null && error.code() != null) ? error.code() : 0;
		}
		catch (RuntimeException ex) {
			return 0;
		}
	}

	private record TwilioError(Integer code) {
	}

}
