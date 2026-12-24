package com.niva.backend.notification.application;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import com.niva.backend.notification.application.TelegramClient.RejectedException;
import com.niva.backend.notification.application.TelegramClient.UnreachableException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The bot's token is part of every address: nothing that fails may show it. */
@ExtendWith(OutputCaptureExtension.class)
class HttpTelegramClientTests {

	private static final String TOKEN = "123456:" + "S".repeat(35);

	private HttpServer telegram;

	private volatile String path;

	private volatile String body;

	private volatile int status = 200;

	private volatile String answer = "{\"ok\":true,\"result\":{\"id\":123456,\"username\":\"city_hospital_bot\"}}";

	@BeforeEach
	void start() throws IOException {
		this.telegram = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		this.telegram.createContext("/", this::handle);
		this.telegram.start();
	}

	@AfterEach
	void stop() {
		this.telegram.stop(0);
	}

	@Test
	void asksForTheBotsNameAndRegistersTheWebhook() {
		assertThat(client().username(TOKEN)).isEqualTo("city_hospital_bot");
		assertThat(this.path).isEqualTo("/bot" + TOKEN + "/getMe");

		client().setWebhook(TOKEN, "https://api.hospital.example/api/v1/webhooks/telegram/x", "secret-1");
		assertThat(this.path).endsWith("/setWebhook");
		assertThat(this.body).contains("\"secret_token\":\"secret-1\"", "\"allowed_updates\":[\"message\"]");
	}

	@Test
	void offersTheButtonThatSharesTheUsersOwnNumber() {
		client().sendMessage(TOKEN, "42", "Share your number, please.", "Share my number");
		assertThat(this.body).contains("\"chat_id\":\"42\"", "\"request_contact\":true", "Share my number");

		client().sendMessage(TOKEN, "42", "Thank you.", null);
		assertThat(this.body).contains("\"remove_keyboard\":true").doesNotContain("request_contact");
	}

	@Test
	void failuresNeitherCarryNorLogTheToken(CapturedOutput output) {
		this.status = 401;
		this.answer = "{\"ok\":false,\"error_code\":401,\"description\":\"Unauthorized\"}";
		assertThatThrownBy(() -> client().username(TOKEN)).isInstanceOf(RejectedException.class)
			.hasNoCause()
			.message()
			.doesNotContain("SSSS");
		this.status = 502;
		assertThatThrownBy(() -> client().sendMessage(TOKEN, "42", "Hi", null))
			.isInstanceOf(UnreachableException.class)
			.hasNoCause();
		HttpTelegramClient down = client();
		this.telegram.stop(0);
		assertThatThrownBy(() -> down.username(TOKEN)).isInstanceOf(UnreachableException.class).hasNoCause();
		assertThat(output).doesNotContain("SSSS");
	}

	private HttpTelegramClient client() {
		return new HttpTelegramClient(RestClient.builder(),
				new TelegramProperties("http://localhost:" + this.telegram.getAddress().getPort()));
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			this.path = exchange.getRequestURI().getPath();
			this.body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			byte[] response = this.answer.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(this.status, response.length);
			exchange.getResponseBody().write(response);
		}
	}

}
