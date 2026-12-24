package com.niva.backend.receptionist.application;

import java.time.Duration;
import java.util.UUID;

import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.ServiceUnavailableException;
import com.niva.backend.shared.web.TooManyRequestsException;

import org.springframework.stereotype.Service;

/**
 * A patient talks with the assistant instead of typing (ADR-0030). The call carries on the conversation: what is
 * said goes through the patient chat API, so consent, limits, urgency and the transcript work as in the chat.
 * The call's audio is never stored.
 */
@Service
public class VoiceCalls {

	private final ReceptionistChat chat;

	private final VoiceAgentClient agent;

	private final LiveKitTokens rooms;

	private final RateLimiter rateLimiter;

	private final ReceptionistProperties properties;

	VoiceCalls(ReceptionistChat chat, VoiceAgentClient agent, LiveKitTokens rooms, RateLimiter rateLimiter,
			ReceptionistProperties properties) {
		this.chat = chat;
		this.agent = agent;
		this.rooms = rooms;
		this.rateLimiter = rateLimiter;
		this.properties = properties;
	}

	public boolean offered() {
		return this.properties.voice().enabled();
	}

	public CallStart start(UUID sessionId) {
		if (!offered()) {
			throw new ServiceUnavailableException("Calls are not set up. Write in the chat instead.");
		}
		ReceptionistSession session = this.chat.requirePatientAccess(sessionId);
		if (this.chat.consent(sessionId).isEmpty()) {
			throw new ConflictException("Agree to the automatic assistant first");
		}
		if (session.getStatus() != SessionStatus.ACTIVE) {
			throw new ConflictException("This conversation can't continue in a call");
		}
		ReceptionistProperties.Voice voice = this.properties.voice();
		if (!this.rateLimiter.tryAcquire("patient-call:" + sessionId, voice.callsPerHour(), Duration.ofHours(1))) {
			throw new TooManyRequestsException();
		}
		boolean simulatedSpeech = this.agent.start(session);
		return new CallStart(voice.livekitUrl(), this.rooms.forCaller(sessionId), simulatedSpeech,
				voice.maxCall().toSeconds());
	}

	/**
	 * @param url of LiveKit
	 * @param token lets the caller into the room for this conversation
	 * @param simulatedSpeech no speech provider is set: the caller has to type
	 */
	public record CallStart(String url, String token, boolean simulatedSpeech, long maxSeconds) {

		@Override
		public String toString() {
			return "CallStart[url=" + this.url + "]";
		}

	}

}
