package com.niva.backend.notification.application;

import java.util.Map;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.identity.StaffInvited;
import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.domain.NotificationTemplate;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class InviteNotifications {

	private final NotificationOutbox outbox;

	private final HospitalDirectory hospitals;

	InviteNotifications(NotificationOutbox outbox, HospitalDirectory hospitals) {
		this.outbox = outbox;
		this.hospitals = hospitals;
	}

	@EventListener
	void on(StaffInvited event) {
		String hospital = this.hospitals.find(event.hospitalId()).orElseThrow().name();
		String role = switch (event.role()) {
			case "HOSPITAL_ADMIN" -> "hospital administrator";
			case "DOCTOR" -> "doctor";
			default -> "receptionist";
		};
		// The link is added at delivery, see NotificationDispatcher.
		this.outbox.enqueue(event.hospitalId(), NotificationChannel.EMAIL, NotificationTemplate.STAFF_INVITE,
				event.email(), event.inviteId(), Map.of("hospital", hospital, "role", role));
	}

}
