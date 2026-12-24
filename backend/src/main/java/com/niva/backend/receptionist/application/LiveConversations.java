package com.niva.backend.receptionist.application;

import java.util.Map;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Tells the front desk as conversations with the assistant go on, on every channel. */
@Component
public class LiveConversations extends HospitalStreams {

	@TransactionalEventListener(fallbackExecution = true)
	void on(ConversationActivity activity) {
		broadcast(activity.hospitalId(), "activity",
				Map.of("sessionId", activity.sessionId(), "status", activity.status()));
	}

	@Scheduled(fixedDelay = 25_000)
	void heartbeat() {
		keepAlive();
	}

}
