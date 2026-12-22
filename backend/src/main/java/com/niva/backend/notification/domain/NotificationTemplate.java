package com.niva.backend.notification.domain;

import java.util.Locale;

/** Each template is a text file: first line = subject, the rest = body. */
public enum NotificationTemplate {

	STAFF_INVITE, PASSWORD_RESET, APPOINTMENT_BOOKED, APPOINTMENT_RESCHEDULED, APPOINTMENT_CANCELLED, APPOINTMENT_REMINDER;

	public String resourcePath() {
		return "notification-templates/" + name().toLowerCase(Locale.ROOT).replace('_', '-') + ".txt";
	}

}
