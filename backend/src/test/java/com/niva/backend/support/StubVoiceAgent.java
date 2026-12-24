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

/** Stands in for the voice agent: records the calls it is asked to join. */
public class StubVoiceAgent implements AutoCloseable {

	public static final String STARTED = "{\"simulatedSpeech\":true}";

	private final HttpServer server;

	private final List<StubAiService.Received> received = new CopyOnWriteArrayList<>();

	private volatile int status = 202;

	private volatile String body = STARTED;

	StubVoiceAgent() throws IOException {
		this.server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		this.server.createContext("/v1/calls", this::handle);
		this.server.start();
	}

	public void answer(int status, String body) {
		this.received.clear();
		this.status = status;
		this.body = body;
	}

	public List<StubAiService.Received> received() {
		return this.received;
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			this.received.add(new StubAiService.Received(exchange.getRequestHeaders().getFirst("Authorization"),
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

	@TestConfiguration(proxyBeanMethods = false)
	public static class Config {

		@Bean
		StubVoiceAgent stubVoiceAgent() {
			try {
				return new StubVoiceAgent();
			}
			catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
		}

		@Bean
		DynamicPropertyRegistrar voiceAgentUrl(StubVoiceAgent agent) {
			return registry -> registry.add("niva.receptionist.voice.agent-url",
					() -> "http://localhost:" + agent.server.getAddress().getPort());
		}

	}

}
