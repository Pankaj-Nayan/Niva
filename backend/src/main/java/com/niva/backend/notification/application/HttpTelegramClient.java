package com.niva.backend.notification.application;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** @see <a href="https://core.telegram.org/bots/api">Telegram Bot API</a> */
@Component
@ConditionalOnProperty(name = "niva.messaging.telegram-client", havingValue = "http", matchIfMissing = true)
class HttpTelegramClient implements TelegramClient {

	private static final Logger log = LoggerFactory.getLogger(HttpTelegramClient.class);

	private final RestClient http;

	HttpTelegramClient(RestClient.Builder builder, TelegramProperties properties) {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
		requests.setReadTimeout(Duration.ofSeconds(10));
		this.http = builder.clone().baseUrl(properties.apiUrl()).requestFactory(requests).build();
	}

	@Override
	public String username(String token) {
		JsonNode answer = call(token, "getMe", Map.of());
		String username = answer.path("result").path("username").asString("");
		if (username.isEmpty()) {
			throw new UnreachableException();
		}
		return username;
	}

	@Override
	public void setWebhook(String token, String url, String secret) {
		call(token, "setWebhook", Map.of("url", url, "secret_token", secret, "allowed_updates", List.of("message")));
	}

	@Override
	public void sendMessage(String token, String chatId, String text, String contactButton) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("chat_id", chatId);
		body.put("text", text);
		body.put("reply_markup", (contactButton == null) ? Map.of("remove_keyboard", true)
				: Map.of("keyboard", List.of(List.of(Map.of("text", contactButton, "request_contact", true))),
						"one_time_keyboard", true, "resize_keyboard", true));
		call(token, "sendMessage", body);
	}

	@Override
	public boolean isLive() {
		return true;
	}

	/** Never with the exception: its message holds the address, and so the token. */
	private JsonNode call(String token, String method, Map<String, ?> body) {
		try {
			return this.http.post()
				.uri("/bot{token}/{method}", token, method)
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				.body(JsonNode.class);
		}
		catch (RestClientResponseException ex) {
			log.warn("Telegram refused {}: HTTP {}", method, ex.getStatusCode().value());
			if (ex.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)
					|| ex.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
				throw new RejectedException();
			}
			throw new UnreachableException();
		}
		catch (RestClientException ex) {
			log.warn("Telegram could not be reached for {}", method);
			throw new UnreachableException();
		}
	}

}
