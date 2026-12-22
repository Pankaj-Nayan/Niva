package com.niva.backend.notification.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.appointment.Appointments;
import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.domain.NotificationRepository;
import com.niva.backend.notification.domain.NotificationStatus;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.shared.privacy.PersonalData;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Messages about the patient's appointments. */
@Component
@Order(2)
class PatientMessageData implements PatientDataSource {

	private final NotificationRepository notifications;

	private final Appointments appointments;

	PatientMessageData(NotificationRepository notifications, Appointments appointments) {
		this.notifications = notifications;
		this.appointments = appointments;
	}

	@Override
	public String name() {
		return "messages";
	}

	@Override
	public List<ExportedMessage> export(PatientInfo patient) {
		return this.notifications.findByReferenceIdInOrderByCreatedAt(this.appointments.idsOf(patient.id()))
			.stream()
			.map(message -> new ExportedMessage(message.getChannel(), message.getTemplate(), message.getRecipient(),
					message.getStatus(), message.getCreatedAt(), message.getSentAt()))
			.toList();
	}

	@Override
	public void erase(PatientInfo patient) {
		List<UUID> ids = this.appointments.idsOf(patient.id());
		if (!ids.isEmpty()) {
			this.notifications.deleteAbout(ids);
		}
	}

	record ExportedMessage(NotificationChannel channel, NotificationTemplate about, @PersonalData String recipient,
			NotificationStatus status, Instant createdAt, Instant sentAt) {

		@Override
		public String toString() {
			return "ExportedMessage[***]";
		}

	}

}
