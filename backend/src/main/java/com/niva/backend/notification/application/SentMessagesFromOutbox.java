package com.niva.backend.notification.application;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.niva.backend.notification.SentMessages;
import com.niva.backend.notification.domain.Notification;
import com.niva.backend.notification.domain.NotificationRepository;

import org.springframework.stereotype.Component;

@Component
class SentMessagesFromOutbox implements SentMessages {

	private final NotificationRepository notifications;

	SentMessagesFromOutbox(NotificationRepository notifications) {
		this.notifications = notifications;
	}

	@Override
	public List<SentMessage> about(Collection<UUID> appointmentIds) {
		return this.notifications.findByReferenceIdInOrderByCreatedAt(appointmentIds)
			.stream()
			.map(SentMessagesFromOutbox::view)
			.toList();
	}

	private static SentMessage view(Notification message) {
		Kind kind = switch (message.getTemplate()) {
			case APPOINTMENT_BOOKED -> Kind.BOOKED;
			case APPOINTMENT_RESCHEDULED -> Kind.RESCHEDULED;
			case APPOINTMENT_CANCELLED -> Kind.CANCELLED;
			case APPOINTMENT_REMINDER -> Kind.REMINDER;
			case STAFF_INVITE, PASSWORD_RESET ->
				throw new IllegalArgumentException("Not about an appointment: " + message.getTemplate());
		};
		Outcome outcome = switch (message.getStatus()) {
			case PENDING -> Outcome.WAITING;
			case SENT -> Outcome.SENT;
			case FAILED, SKIPPED -> Outcome.NOT_SENT;
		};
		return new SentMessage(message.getReferenceId(), kind, message.getChannel(), outcome,
				(message.getSentAt() != null) ? message.getSentAt() : message.getCreatedAt());
	}

}
