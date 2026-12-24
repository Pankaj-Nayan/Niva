package com.niva.backend.receptionist.application;

import java.util.Map;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Live alerts about urgent conversations and care cases, for the staff who take them. */
@Component
public class UrgentAlerts extends HospitalStreams {

	@TransactionalEventListener(fallbackExecution = true)
	void on(UrgentConversationChanged change) {
		broadcast(change.hospitalId(), "urgent",
				Map.of("sessionId", change.sessionId(), "urgency", change.urgency(), "status", change.status()));
	}

	@TransactionalEventListener(fallbackExecution = true)
	void on(CareCaseChanged change) {
		broadcast(change.hospitalId(), "case", Map.of("caseId", change.caseId(), "sessionId", change.sessionId(),
				"state", change.state(), "urgency", change.urgency()));
	}

	@Scheduled(fixedDelay = 25_000)
	void heartbeat() {
		keepAlive();
	}

}
