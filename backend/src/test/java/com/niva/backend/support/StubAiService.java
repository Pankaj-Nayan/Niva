package com.niva.backend.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** Stands in for the AI receptionist service: records requests and gives a fixed answer. */
public class StubAiService implements AutoCloseable {

	public static final String GREETING = """
			{"reply":"Hello!","intent":"INFORMATION","awaitingConfirmation":false,"handoff":false}""";

	private final HttpServer server;

	private final List<Received> received = new CopyOnWriteArrayList<>();

	private volatile int status = 200;

	private volatile String body = GREETING;

	StubAiService() throws IOException {
		this.server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		this.server.createContext("/v1/chat", this::handle);
		this.server.start();
	}

	public void answer(int status, String body) {
		this.received.clear();
		this.status = status;
		this.body = body;
	}

	public List<Received> received() {
		return this.received;
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			this.received.add(new Received(exchange.getRequestHeaders().getFirst("Authorization"),
					exchange.getRequestHeaders().getFirst("X-Correlation-Id"),
					new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
			byte[] response = this.body.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(this.status, response.length);
			exchange.getResponseBody().write(response);
		}
	}

	@Override
	public void close() {
		this.server.stop(0);
	}

	public record Received(String authorization, String correlationId, String body) {
	}

	@TestConfiguration(proxyBeanMethods = false)
	public static class Config {

		@Bean
		StubAiService stubAiService() {
			try {
				return new StubAiService();
			}
			catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
		}

		@Bean
		DynamicPropertyRegistrar aiServiceUrl(StubAiService service) {
			return registry -> registry.add("niva.receptionist.ai-url",
					() -> "http://localhost:" + service.server.getAddress().getPort());
		}

	}

}
