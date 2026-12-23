package com.niva.backend.receptionist.application;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Live alerts to the staff of a hospital, as server-sent events. An event only names the conversation: staff
 * load the details with their own access, which is logged.
 *
 * <p>Held in memory: with several backend instances, each tells the staff connected to it. A stream ends when
 * the access token it was opened with expires, so that a revoked user stops hearing at the latest then; the
 * page opens a new one with a fresh token.
 */
@Component
public class UrgentAlerts {

	private static final Logger log = LoggerFactory.getLogger(UrgentAlerts.class);

	private static final Duration LONGEST = Duration.ofMinutes(30);

	private static final int MAX_STREAMS_PER_HOSPITAL = 200;

	private final Map<UUID, Set<SseEmitter>> streams = new ConcurrentHashMap<>();

	/** @param until when the caller's access token expires */
	public SseEmitter open(UUID hospitalId, Instant until, Instant now) {
		Duration left = Duration.between(now, until);
		long timeout = Math.max(1, Math.min(left.toMillis(), LONGEST.toMillis()));
		SseEmitter emitter = new SseEmitter(timeout);
		Set<SseEmitter> ofHospital = this.streams.computeIfAbsent(hospitalId, id -> ConcurrentHashMap.newKeySet());
		if (ofHospital.size() >= MAX_STREAMS_PER_HOSPITAL) {
			emitter.complete();
			return emitter;
		}
		ofHospital.add(emitter);
		Runnable remove = () -> ofHospital.remove(emitter);
		emitter.onCompletion(remove);
		emitter.onTimeout(() -> {
			remove.run();
			emitter.complete();
		});
		emitter.onError(error -> remove.run());
		send(emitter, SseEmitter.event().name("ready").data("{}", MediaType.APPLICATION_JSON));
		return emitter;
	}

	@TransactionalEventListener(fallbackExecution = true)
	void on(UrgentConversationChanged change) {
		Map<String, Object> data = Map.of("sessionId", change.sessionId(), "urgency", change.urgency(), "status",
				change.status());
		for (SseEmitter emitter : List.copyOf(this.streams.getOrDefault(change.hospitalId(), Set.of()))) {
			send(emitter, SseEmitter.event().name("urgent").data(data, MediaType.APPLICATION_JSON));
		}
	}

	@TransactionalEventListener(fallbackExecution = true)
	void on(CareCaseChanged change) {
		Map<String, Object> data = Map.of("caseId", change.caseId(), "sessionId", change.sessionId(), "state",
				change.state(), "urgency", change.urgency());
		for (SseEmitter emitter : List.copyOf(this.streams.getOrDefault(change.hospitalId(), Set.of()))) {
			send(emitter, SseEmitter.event().name("case").data(data, MediaType.APPLICATION_JSON));
		}
	}

	/** Keeps proxies from closing a quiet stream, and finds streams whose page is gone. */
	@Scheduled(fixedDelay = 25_000)
	void heartbeat() {
		this.streams.values().forEach(ofHospital -> List.copyOf(ofHospital)
			.forEach(emitter -> send(emitter, SseEmitter.event().comment("keep-alive"))));
	}

	int openStreams(UUID hospitalId) {
		return this.streams.getOrDefault(hospitalId, Set.of()).size();
	}

	private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
		try {
			emitter.send(event);
		}
		catch (IOException | IllegalStateException ex) {
			log.debug("alert stream closed: {}", ex.getClass().getSimpleName());
			this.streams.values().forEach(ofHospital -> ofHospital.remove(emitter));
			emitter.completeWithError(ex);
		}
	}

}
