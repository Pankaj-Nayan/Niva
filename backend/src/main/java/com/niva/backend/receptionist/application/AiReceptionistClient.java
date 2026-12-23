package com.niva.backend.receptionist.application;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.niva.backend.receptionist.domain.MessageSource;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.privacy.PersonalData;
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

/** Calls the AI receptionist service. Not retried here: a turn can have effects. */
@Component
class AiReceptionistClient {

	private static final Logger log = LoggerFactory.getLogger(AiReceptionistClient.class);

	private final RestClient http;

	private final ServiceTokenIssuer tokens;

	AiReceptionistClient(RestClient.Builder builder, ServiceTokenIssuer tokens, ReceptionistProperties properties) {
		// HTTP/1.1, because the JDK client would otherwise try an upgrade that uvicorn doesn't support.
		HttpClient client = HttpClient.newBuilder()
			.version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(3))
			.build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
		requests.setReadTimeout(properties.aiTimeout());
		this.http = builder.baseUrl(properties.aiUrl()).requestFactory(requests).build();
		this.tokens = tokens;
	}

	AiReply chat(ReceptionistSession session, String message) {
		UUID hospitalId = session.getHospitalId();
		try {
			AiReply reply = this.http.post()
				.uri("/v1/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.headers(headers -> {
					headers.setBearerAuth(this.tokens.chatToken(hospitalId, session.getId()));
					String correlationId = CorrelationIdFilter.current();
					if (correlationId != null) {
						headers.set(CorrelationIdFilter.HEADER, correlationId);
					}
				})
				.body(new AiRequest(message, session.getLanguage().code(),
						this.tokens.toolToken(hospitalId, session.getId()), session.getVerifiedPhone()))
				.retrieve()
				.body(AiReply.class);
			if (reply == null || reply.reply() == null) {
				throw new RestClientException("empty answer");
			}
			return reply;
		}
		catch (HttpClientErrorException.Conflict ex) {
			throw new ConflictException("The previous message is still being answered");
		}
		catch (RestClientException ex) {
			// Without the message, which can quote the response body.
			log.warn("AI receptionist call failed: {}", ex.getClass().getSimpleName());
			throw new ServiceUnavailableException("The AI receptionist is not available right now. Try again.");
		}
	}

	/** @param verifiedPhone the only number this caller may use, or null if staff are typing */
	private record AiRequest(String message, String language, String toolToken, @PersonalData String verifiedPhone) {

		@Override
		public String toString() {
			return "AiRequest[***]";
		}

	}

	/**
	 * @param urgency of the whole conversation, NONE, MEDIUM or HIGH
	 * @param urgencySummary for staff, only in the turn urgency rose; has the caller's words
	 */
	record AiReply(String reply, String intent, boolean awaitingConfirmation, boolean handoff, String handoffReason,
			AiAction action, MessageSource source, String urgency, List<String> urgencySigns,
			@PersonalData String urgencySummary) {

		@Override
		public String toString() {
			return "AiReply[handoff=" + this.handoff + "]";
		}

	}

	record AiAction(String type, UUID appointmentId) {
	}

}
