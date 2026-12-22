package com.niva.backend.notification;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** What was sent to patients about their appointments, without the texts: those aren't kept. */
public interface SentMessages {

	/** Oldest first. The caller has to make sure that the reader may know about these appointments. */
	List<SentMessage> about(Collection<UUID> appointmentIds);

	/** @param at when it was sent, or else created */
	record SentMessage(UUID appointmentId, Kind kind, NotificationChannel channel, Outcome outcome, Instant at) {
	}

	enum Kind {

		BOOKED, RESCHEDULED, CANCELLED, REMINDER

	}

	enum Outcome {

		WAITING, SENT, NOT_SENT

	}

}
