package com.niva.backend.notification.application;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;

import com.niva.backend.notification.SmsSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends through Twilio's Messages API. Success means that Twilio accepted the message, not that it
 * arrived. Nothing is repeated here: after a timeout the message may be on its way already.
 * @see <a href="https://www.twilio.com/docs/messaging/api/message-resource">Messages resource</a>
 */
@Component
@ConditionalOnProperty(name = "niva.notification.sms-sender", havingValue = "twilio")
class TwilioSmsSender implements SmsSender {

	private static final Logger log = LoggerFactory.getLogger(TwilioSmsSender.class);

	/** Not a phone number, opted out, not a mobile number. */
	private static final Set<Integer> NUMBER_REFUSED = Set.of(21211, 21610, 21614);

	private static final long MAX_VALIDITY_SECONDS = 36_000;

	private final RestClient http;

	private final TwilioProperties properties;

	TwilioSmsSender(RestClient.Builder builder, TwilioProperties properties) {
		properties.validate();
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
		requests.setReadTimeout(Duration.ofSeconds(10));
		this.http = builder.baseUrl(properties.baseUrl())
			.requestFactory(requests)
			.defaultHeaders(headers -> headers.setBasicAuth(properties.apiKeySid(), properties.apiKeySecret()))
			.build();
		this.properties = properties;
	}

	@Override
	public void send(String phone, String text, Duration validFor) {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("To", phone);
		form.add("Body", text);
		form.add("ValidityPeriod", String.valueOf(Math.clamp(validFor.toSeconds(), 1, MAX_VALIDITY_SECONDS)));
		if (StringUtils.hasText(this.properties.messagingServiceSid())) {
			form.add("MessagingServiceSid", this.properties.messagingServiceSid());
		}
		else {
			form.add("From", this.properties.from());
		}
		try {
			ResponseEntity<Void> answer = this.http.post()
				.uri("/2010-04-01/Accounts/{account}/Messages.json", this.properties.accountSid())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.accept(MediaType.APPLICATION_JSON)
				.body(form)
				.retrieve()
				.toBodilessEntity();
			if (!answer.getStatusCode().is2xxSuccessful()) { // a redirect, for example
				throw new TwilioException("Unexpected answer: HTTP " + answer.getStatusCode().value());
			}
		}
		catch (RestClientResponseException ex) {
			int code = errorCode(ex);
			// Never with the exception or its text: Twilio's answers quote the number.
			log.warn("Twilio rejected an SMS: HTTP {}, error {}", ex.getStatusCode().value(), code);
			if (NUMBER_REFUSED.contains(code)) {
				throw new NumberRefusedException();
			}
			throw new TwilioException("Twilio error " + code);
		}
		catch (RestClientException ex) {
			throw new TwilioException("Twilio could not be reached");
		}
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

	static class TwilioException extends RuntimeException {

		TwilioException(String message) {
			super(message);
		}

	}

}
