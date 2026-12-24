package com.niva.backend.notification.application;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.domain.Notification;
import com.niva.backend.notification.domain.NotificationRepository;
import com.niva.backend.notification.domain.NotificationStatus;
import com.niva.backend.notification.domain.NotificationTemplate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the hospital sent or tried to send, for staff to see when a message didn't arrive. Recipients are masked:
 * staff see that the right number was used, not the number.
 */
@Service
public class Outbox {

	private final NotificationRepository notifications;

	Outbox(NotificationRepository notifications) {
		this.notifications = notifications;
	}

	/** Messages to patients; invitations and password resets for staff are not shown. */
	private static final Set<NotificationTemplate> TO_PATIENTS = EnumSet.of(NotificationTemplate.APPOINTMENT_BOOKED,
			NotificationTemplate.APPOINTMENT_RESCHEDULED, NotificationTemplate.APPOINTMENT_CANCELLED,
			NotificationTemplate.APPOINTMENT_REMINDER);

	/** Newest first. */
	@Transactional(readOnly = true)
	public Page<Entry> list(NotificationStatus status, NotificationChannel channel, int page, int size) {
		return this.notifications
			.findFiltered(TO_PATIENTS, status, channel, PageRequest.of(page, size, Sort.by("createdAt", "id").descending()))
			.map(Entry::from);
	}

	/** Keeps the country code and the last three digits, or the first letter and the domain of an address. */
	static String mask(String recipient) {
		int at = recipient.indexOf('@');
		if (at > 0) {
			return recipient.charAt(0) + "•••" + recipient.substring(at);
		}
		if (recipient.length() < 8) {
			return "•••";
		}
		String country = recipient.startsWith("+91") ? "+91" : recipient.substring(0, 2);
		return country + " •••••" + recipient.substring(recipient.length() - 3);
	}

	/**
	 * @param fallbackOf the WhatsApp message this SMS replaces
	 * @param referenceId the appointment or invite the message is about
	 */
	public record Entry(UUID id, NotificationChannel channel, NotificationTemplate template, NotificationStatus status,
			String recipient, int attempts, String lastError, Instant createdAt, Instant sentAt, UUID fallbackOf,
			UUID referenceId) {

		static Entry from(Notification notification) {
			return new Entry(notification.getId(), notification.getChannel(), notification.getTemplate(),
					notification.getStatus(), mask(notification.getRecipient()), notification.getAttempts(),
					notification.getLastError(), notification.getCreatedAt(), notification.getSentAt(),
					notification.getFallbackOf(), notification.getReferenceId());
		}

	}

}
