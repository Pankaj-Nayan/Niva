package com.niva.backend.notification.application;

import java.util.Map;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.identity.StaffInvited;
import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.shared.i18n.Language;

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
		HospitalInfo hospital = this.hospitals.find(event.hospitalId()).orElseThrow();
		// The link is added at delivery, see NotificationDispatcher.
		this.outbox.enqueue(event.hospitalId(), NotificationChannel.EMAIL, NotificationTemplate.STAFF_INVITE,
				hospital.language(), event.email(), event.inviteId(), Map.of("hospital", hospital.name(), "role", roleName(event.role(), hospital.language())));
	}

	private static String roleName(String role, Language language) {
		return switch (role) {
			case "HOSPITAL_ADMIN" -> switch (language) {
				case ENGLISH -> "hospital administrator";
				case HINDI -> "अस्पताल प्रशासक";
				case KANNADA -> "ಆಸ್ಪತ್ರೆ ನಿರ್ವಾಹಕ";
			};
			case "DOCTOR" -> switch (language) {
				case ENGLISH -> "doctor";
				case HINDI -> "डॉक्टर";
				case KANNADA -> "ವೈದ್ಯರು";
			};
			default -> switch (language) {
				case ENGLISH -> "receptionist";
				case HINDI -> "रिसेप्शनिस्ट";
				case KANNADA -> "ಸ್ವಾಗತಕಾರರು";
			};
		};
	}

}
