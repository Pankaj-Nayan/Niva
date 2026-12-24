package com.niva.backend.receptionist.application;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.CorrelationIdFilter;
import com.niva.backend.shared.web.ServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Asks the voice agent to join a call. It then speaks for the caller with a token of their own. */
@Component
class VoiceAgentClient {

	private static final Logger log = LoggerFactory.getLogger(VoiceAgentClient.class);

	private final RestClient http;

	private final ServiceTokenIssuer tokens;

	private final LiveKitTokens rooms;

	private final ReceptionistProperties properties;

	VoiceAgentClient(RestClient.Builder builder, ServiceTokenIssuer tokens, LiveKitTokens rooms,
			ReceptionistProperties properties) {
		// HTTP/1.1, because the JDK client would otherwise try an upgrade that uvicorn doesn't support.
		HttpClient client = HttpClient.newBuilder()
			.version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(3))
			.build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
		requests.setReadTimeout(Duration.ofSeconds(10));
		this.http = builder.baseUrl(properties.voice().agentUrl()).requestFactory(requests).build();
		this.tokens = tokens;
		this.rooms = rooms;
		this.properties = properties;
	}

	/** @return whether the agent has no speech provider, so the caller has to type */
	boolean start(ReceptionistSession session) {
		UUID hospitalId = session.getHospitalId();
		UUID sessionId = session.getId();
		ReceptionistProperties.Voice voice = this.properties.voice();
		try {
			Started started = this.http.post()
				.uri("/v1/calls")
				.contentType(MediaType.APPLICATION_JSON)
				.headers(headers -> {
					headers.setBearerAuth(this.tokens.voiceToken(hospitalId, sessionId));
					String correlationId = CorrelationIdFilter.current();
					if (correlationId != null) {
						headers.set(CorrelationIdFilter.HEADER, correlationId);
					}
				})
				.body(new CallRequest(LiveKitTokens.room(sessionId), voice.agentLivekitUrl(),
						this.rooms.forAgent(sessionId), this.tokens.callerToken(hospitalId, sessionId),
						session.getLanguage().code(), voice.maxCall().toSeconds()))
				.retrieve()
				.body(Started.class);
			if (started == null) {
				throw new RestClientException("empty answer");
			}
			return started.simulatedSpeech();
		}
		catch (HttpClientErrorException.Conflict ex) {
			throw new ConflictException("This conversation is already in a call");
		}
		catch (RestClientException ex) {
			// Without the message, which can quote the response body.
			log.warn("Voice agent call failed: {}", ex.getClass().getSimpleName());
			throw new ServiceUnavailableException("Calls are not available right now. Write in the chat instead.");
		}
	}

	private record CallRequest(String room, String livekitUrl, String agentToken, String patientToken, String language,
			long maxSeconds) {

		@Override
		public String toString() {
			return "CallRequest[room=" + this.room + "]";
		}

	}

	private record Started(boolean simulatedSpeech) {
	}

}
